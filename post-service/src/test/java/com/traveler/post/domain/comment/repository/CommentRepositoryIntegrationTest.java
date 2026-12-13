package com.traveler.post.domain.comment.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.traveler.post.domain.comment.entity.Comment;
import com.traveler.post.domain.post.entity.Post;
import com.traveler.post.testsupport.JpaSliceTestSupport;
import com.traveler.post.testsupport.fixture.PostFixture;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.PageRequest;

class CommentRepositoryIntegrationTest extends JpaSliceTestSupport {

    private static final Long MEMBER_ID = 2L;
    private static final Long OTHER_MEMBER_ID = 3L;

    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private EntityManager em;

    @Test
    @DisplayName("만료된 소프트 삭제 댓글을 조회해 배치 삭제하면 실제로 지워지고 다시 조회되지 않는다")
    void expiredCommentsAreFoundAndDeleted() {
        Post post = PostFixture.post(1L);
        em.persist(post);
        Comment expired = persistComment(post, true);
        Comment active = persistComment(post, false);
        em.flush();
        em.clear();

        Instant threshold = Instant.now().plus(1, ChronoUnit.MINUTES);
        List<Long> ids = commentRepository
                .findExpiredCommentIds(threshold, PageRequest.of(0, 500))
                .getContent();

        assertThat(ids).containsExactly(expired.getId());

        commentRepository.hardDeleteCommentsByIds(ids);

        assertThat(commentRepository.findExpiredCommentIds(threshold, PageRequest.of(0, 500)))
                .isEmpty();
        assertThat(count(expired.getId())).isZero();
        assertThat(count(active.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("관리자용 잠금 조회(FOR UPDATE)는 소프트 삭제된 댓글도 찾는다")
    void findByIdForAdminWithLockFindsDeletedComment() {
        // given
        Post post = persistPost();
        Comment deleted = persistComment(post, true);
        em.flush();
        em.clear();

        // when
        Optional<Comment> found = commentRepository.findByIdForAdminWithLock(deleted.getId());

        // then
        assertThat(found).hasValueSatisfying(comment -> {
            assertThat(comment.getId()).isEqualTo(deleted.getId());
            assertThat(comment.isDeleted()).isTrue();
        });
    }

    @Test
    @DisplayName("잠금 조회(@Lock)는 살아 있는 댓글을 찾는다")
    void findByIdWithLockFindsActiveComment() {
        // given
        Post post = persistPost();
        Comment active = persistComment(post, false);
        em.flush();
        em.clear();

        // when
        Optional<Comment> found = commentRepository.findByIdWithLock(active.getId());

        // then
        assertThat(found).map(Comment::getId).hasValue(active.getId());
    }

    @Test
    @DisplayName("잠금 조회(@Lock)는 소프트 삭제된 댓글을 찾지 않는다")
    void findByIdWithLockSkipsDeletedComment() {
        // given
        Post post = persistPost();
        Comment deleted = persistComment(post, true);
        em.flush();
        em.clear();

        // when
        Optional<Comment> found = commentRepository.findByIdWithLock(deleted.getId());

        // then
        assertThat(found).isEmpty();
    }

    @Test
    @DisplayName("회원별 잠금 조회는 그 회원의 살아 있는 댓글만 ID 순으로 개수 제한만큼 가져온다")
    void findByMemberIdOrderByIdAscReturnsActiveCommentsOfMemberInIdOrderUpToLimit() {
        // given
        Post post = persistPost();
        Comment first = persistComment(post, MEMBER_ID, false);
        Comment second = persistComment(post, MEMBER_ID, false);
        persistComment(post, MEMBER_ID, false);
        persistComment(post, MEMBER_ID, true);
        persistComment(post, OTHER_MEMBER_ID, false);
        em.flush();
        em.clear();

        // when
        List<Comment> found = commentRepository.findByMemberIdOrderByIdAsc(MEMBER_ID, Limit.of(2));

        // then
        assertThat(found).extracting(Comment::getId).containsExactly(first.getId(), second.getId());
    }

    private Post persistPost() {
        Post post = PostFixture.post(1L);
        em.persist(post);
        return post;
    }

    private Comment persistComment(Post post, boolean deleted) {
        return persistComment(post, MEMBER_ID, deleted);
    }

    private Comment persistComment(Post post, Long memberId, boolean deleted) {
        Comment comment = Comment.builder()
                .memberId(memberId)
                .post(post)
                .content("comment")
                .star(5)
                .build();
        if (deleted) {
            comment.delete();
        }
        em.persist(comment);
        return comment;
    }

    private long count(Long id) {
        return ((Number) em.createNativeQuery("SELECT COUNT(*) FROM comment WHERE id = ?1")
                        .setParameter(1, id)
                        .getSingleResult())
                .longValue();
    }
}
