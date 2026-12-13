package com.traveler.post.domain.post.repository;

import static com.traveler.post.testsupport.fixture.PostFixture.MEMBER_1_KEY;
import static com.traveler.post.testsupport.fixture.PostFixture.MEMBER_1_KEY_2;
import static org.assertj.core.api.Assertions.assertThat;

import com.traveler.post.domain.post.entity.Post;
import com.traveler.post.domain.post.entity.PostImage;
import com.traveler.post.domain.post.entity.TravelPlace;
import com.traveler.post.testsupport.JpaSliceTestSupport;
import com.traveler.post.testsupport.fixture.PostFixture;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

// 네이티브 쿼리와 락 힌트가 MySQL에서 문법 오류 없이 실행되고 결과가 맞는지만 본다. 실제 경합 차단은 동시성 테스트가 맡는다.
// findExpiredPostIds, findTravelPlaceIdsByPostIds, hardDeletePostsByIds는 PostHardDeleterIntegrationTest가 실행한다.
class PostRepositoryIntegrationTest extends JpaSliceTestSupport {

    private static final Long MEMBER_ID = 1L;
    private static final Long OTHER_MEMBER_ID = 2L;

    @Autowired
    private PostRepository postRepository;

    @Autowired
    private EntityManager em;

    @Test
    @DisplayName("상세 잠금 조회는 장소와 이미지를 함께 읽어 온다")
    void findByIdWithDetailsForUpdateFetchesTravelPlaceAndImages() {
        // given
        Post post = Post.builder()
                .memberId(MEMBER_ID)
                .title("제목")
                .content("본문")
                .travelPlace(TravelPlace.builder().name("장소").build())
                .build();
        post.addPostImage(MEMBER_1_KEY, 1);
        post.addPostImage(MEMBER_1_KEY_2, 2);
        em.persist(post);
        em.flush();
        em.clear();

        // when
        Optional<Post> found = postRepository.findByIdWithDetailsForUpdate(post.getId());

        // then
        assertThat(found).hasValueSatisfying(p -> {
            assertThat(Hibernate.isInitialized(p.getTravelPlace())).isTrue();
            assertThat(p.getTravelPlace().getName()).isEqualTo("장소");
            assertThat(Hibernate.isInitialized(p.getImages())).isTrue();
            assertThat(p.getImages())
                    .extracting(PostImage::getImageKey)
                    .containsExactlyInAnyOrder(MEMBER_1_KEY, MEMBER_1_KEY_2);
        });
    }

    @Test
    @DisplayName("잠금 조회는 살아 있는 게시글을 찾고 소프트 삭제된 게시글은 찾지 않는다")
    void findByIdForUpdateSkipsDeletedPost() {
        // given
        Post active = persistPost(MEMBER_ID, false);
        Post deleted = persistPost(MEMBER_ID, true);
        em.flush();
        em.clear();

        // when
        Optional<Post> foundActive = postRepository.findByIdForUpdate(active.getId());
        Optional<Post> foundDeleted = postRepository.findByIdForUpdate(deleted.getId());

        // then
        assertThat(foundActive).map(Post::getId).hasValue(active.getId());
        assertThat(foundDeleted).isEmpty();
    }

    @Test
    @DisplayName("회원별 잠금 조회는 그 회원의 살아 있는 게시글만 ID 순으로 개수 제한만큼 가져온다")
    void findForUpdateByMemberIdReturnsActivePostsOfMemberInIdOrderUpToLimit() {
        // given
        Post first = persistPost(MEMBER_ID, false);
        Post second = persistPost(MEMBER_ID, false);
        persistPost(MEMBER_ID, false);
        persistPost(MEMBER_ID, true);
        persistPost(OTHER_MEMBER_ID, false);
        em.flush();
        em.clear();

        // when
        List<Post> found = postRepository.findForUpdateByMemberIdOrderByIdAsc(MEMBER_ID, Limit.of(2));

        // then
        assertThat(found).extracting(Post::getId).containsExactly(first.getId(), second.getId());
    }

    @Test
    @DisplayName("관리자 목록 조회는 삭제 여부 조건이 없으면 삭제된 게시글까지 세고, 조건이 있으면 그 상태만 가져온다")
    void findAllForAdminFiltersByDeletedFlag() {
        // given
        Post active = persistPost(MEMBER_ID, false);
        Post deleted = persistPost(MEMBER_ID, true);
        em.flush();
        em.clear();

        // when
        Page<Post> all = postRepository.findAllForAdmin(null, PageRequest.of(0, 1));
        Page<Post> onlyDeleted = postRepository.findAllForAdmin(true, PageRequest.of(0, 10));
        Page<Post> onlyActive = postRepository.findAllForAdmin(false, PageRequest.of(0, 10));

        // then
        assertThat(all.getTotalElements()).isEqualTo(2);
        assertThat(all.getContent()).hasSize(1);
        assertThat(onlyDeleted.getContent()).extracting(Post::getId).containsExactly(deleted.getId());
        assertThat(onlyActive.getContent()).extracting(Post::getId).containsExactly(active.getId());
    }

    @Test
    @DisplayName("관리자 단건 조회는 소프트 삭제된 게시글도 찾는다")
    void findByIdForAdminFindsDeletedPost() {
        // given
        Post deleted = persistPost(MEMBER_ID, true);
        em.flush();
        em.clear();

        // when
        Optional<Post> found = postRepository.findByIdForAdmin(deleted.getId());

        // then
        assertThat(found).hasValueSatisfying(p -> {
            assertThat(p.getId()).isEqualTo(deleted.getId());
            assertThat(p.isDeleted()).isTrue();
        });
    }

    @Test
    @DisplayName("관리자용 잠금 조회(FOR UPDATE)는 소프트 삭제된 게시글도 찾는다")
    void findByIdForAdminWithLockFindsDeletedPost() {
        // given
        Post deleted = persistPost(MEMBER_ID, true);
        em.flush();
        em.clear();

        // when
        Optional<Post> found = postRepository.findByIdForAdminWithLock(deleted.getId());

        // then
        assertThat(found).hasValueSatisfying(p -> {
            assertThat(p.getId()).isEqualTo(deleted.getId());
            assertThat(p.isDeleted()).isTrue();
        });
    }

    private Post persistPost(Long memberId, boolean deleted) {
        Post post = PostFixture.post(memberId);
        if (deleted) {
            post.delete();
        }
        em.persist(post);
        return post;
    }
}
