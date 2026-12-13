package com.traveler.post.domain.comment.service;

import static com.traveler.post.testsupport.fixture.CommentFixture.comment;
import static com.traveler.post.testsupport.fixture.PostFixture.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.traveler.common.support.logging.audit.AuditLogger;
import com.traveler.post.domain.comment.dto.event.CommentEvent;
import com.traveler.post.domain.comment.dto.message.CommentMessage;
import com.traveler.post.domain.comment.entity.Comment;
import com.traveler.post.domain.comment.mapper.AdminCommentMapper;
import com.traveler.post.domain.comment.mapper.CommentMapper;
import com.traveler.post.domain.comment.repository.CommentRepository;
import com.traveler.post.domain.post.entity.Post;
import com.traveler.post.domain.post.entity.PostStats;
import com.traveler.post.domain.post.repository.PostRepository;
import com.traveler.post.domain.post.support.PostStatsSlots;
import com.traveler.post.global.exception.PostServiceException;
import com.traveler.post.global.exception.code.PostServiceErrorCode;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class AdminCommentServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long POST_ID = 10L;
    private static final Long COMMENT_ID = 100L;
    private static final int STAR = 4;

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private PostRepository postRepository;

    @Mock
    private PostStatsSlots postStatsSlots;

    @Mock
    private AdminCommentMapper adminCommentMapper;

    @Mock
    private CommentMapper commentMapper;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private PostStats postStats;

    private AdminCommentService adminCommentService;

    @BeforeEach
    void setUp() {
        // AuditLogger는 로그만 남기는 구체 클래스라 실제 객체를 쓴다
        adminCommentService = new AdminCommentService(
                commentRepository,
                postRepository,
                postStatsSlots,
                adminCommentMapper,
                commentMapper,
                eventPublisher,
                new AuditLogger());
    }

    @Nested
    @DisplayName("관리자 댓글 삭제")
    class DeleteComment {

        @Test
        @DisplayName("이미 삭제된 댓글이면 COMMENT_ALREADY_DELETED로 실패하고 게시글을 잠그지 않으며 통계·이벤트가 없다")
        void deleteFailsWhenAlreadyDeleted() {
            // given
            Comment comment = comment(COMMENT_ID, MEMBER_ID, post(POST_ID, MEMBER_ID), STAR);
            comment.delete();
            given(commentRepository.findByIdForAdminWithLock(COMMENT_ID)).willReturn(Optional.of(comment));

            // when & then
            assertThatThrownBy(() -> adminCommentService.deleteComment(COMMENT_ID))
                    .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                            .isEqualTo(PostServiceErrorCode.COMMENT_ALREADY_DELETED));
            verify(postRepository, never()).findByIdForAdminWithLock(any());
            verify(postStatsSlots, never()).getRandom(any());
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("부모 게시글이 살아 있으면 댓글을 삭제하고 통계 슬롯에서 별점을 뺀 뒤 일반 삭제 이벤트를 발행한다")
        void deletePublishesDeletedEventWhenPostActive() {
            // given
            Post post = post(POST_ID, MEMBER_ID);
            Comment comment = comment(COMMENT_ID, MEMBER_ID, post, STAR);
            CommentEvent.Deleted event = new CommentEvent.Deleted(new CommentMessage.DeletedDTO(COMMENT_ID), POST_ID);
            given(commentRepository.findByIdForAdminWithLock(COMMENT_ID)).willReturn(Optional.of(comment));
            given(postRepository.findByIdForAdminWithLock(POST_ID)).willReturn(Optional.of(post));
            given(postStatsSlots.getRandom(POST_ID)).willReturn(postStats);
            given(commentMapper.toDeletedEvent(comment)).willReturn(event);

            // when
            adminCommentService.deleteComment(COMMENT_ID);

            // then
            assertThat(comment.isDeleted()).isTrue();
            verify(postStats).removeComment(STAR);
            verify(eventPublisher).publishEvent(event);
            verify(eventPublisher, never()).publishEvent(any(CommentEvent.AdminDeleted.class));
        }

        @Test
        @DisplayName("부모 게시글이 삭제됐으면 통계 슬롯에서 별점을 빼고 검색 반영 없는 관리자 삭제 이벤트만 발행한다")
        void deletePublishesAdminDeletedEventWhenPostDeleted() {
            // given
            Post post = post(POST_ID, MEMBER_ID);
            post.delete();
            Comment comment = comment(COMMENT_ID, MEMBER_ID, post, STAR);
            CommentMessage.DeletedDTO msg = new CommentMessage.DeletedDTO(COMMENT_ID);
            given(commentRepository.findByIdForAdminWithLock(COMMENT_ID)).willReturn(Optional.of(comment));
            given(postRepository.findByIdForAdminWithLock(POST_ID)).willReturn(Optional.of(post));
            given(postStatsSlots.getRandom(POST_ID)).willReturn(postStats);
            given(commentMapper.toDeletedMsgDTO(comment)).willReturn(msg);

            // when
            adminCommentService.deleteComment(COMMENT_ID);

            // then
            assertThat(comment.isDeleted()).isTrue();
            verify(postStats).removeComment(STAR);
            verify(eventPublisher).publishEvent(new CommentEvent.AdminDeleted(msg, POST_ID));
            verify(commentMapper, never()).toDeletedEvent(any());
        }
    }

    @Nested
    @DisplayName("관리자 댓글 복구")
    class RestoreComment {

        @Test
        @DisplayName("삭제되지 않은 댓글이면 COMMENT_NOT_DELETED로 실패하고 게시글을 잠그지 않는다")
        void restoreFailsWhenNotDeleted() {
            // given
            Comment comment = comment(COMMENT_ID, MEMBER_ID, post(POST_ID, MEMBER_ID), STAR);
            given(commentRepository.findByIdForAdminWithLock(COMMENT_ID)).willReturn(Optional.of(comment));

            // when & then
            assertThatThrownBy(() -> adminCommentService.restoreComment(COMMENT_ID))
                    .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                            .isEqualTo(PostServiceErrorCode.COMMENT_NOT_DELETED));
            verify(postRepository, never()).findByIdForAdminWithLock(any());
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("부모 게시글이 삭제됐으면 COMMENT_PARENT_POST_DELETED로 실패하고 댓글은 삭제 상태로 남으며 통계·이벤트가 없다")
        void restoreFailsWhenParentPostDeleted() {
            // given
            Post post = post(POST_ID, MEMBER_ID);
            post.delete();
            Comment comment = comment(COMMENT_ID, MEMBER_ID, post, STAR);
            comment.delete();
            given(commentRepository.findByIdForAdminWithLock(COMMENT_ID)).willReturn(Optional.of(comment));
            given(postRepository.findByIdForAdminWithLock(POST_ID)).willReturn(Optional.of(post));

            // when & then
            assertThatThrownBy(() -> adminCommentService.restoreComment(COMMENT_ID))
                    .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                            .isEqualTo(PostServiceErrorCode.COMMENT_PARENT_POST_DELETED));
            assertThat(comment.isDeleted()).isTrue();
            verify(postStatsSlots, never()).getRandom(any());
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("삭제된 댓글의 부모 게시글이 살아 있으면 댓글을 복구하고 통계 슬롯에 별점을 더한 뒤 생성 이벤트로 재색인한다")
        void restoreRestoresCommentAndPublishesCreatedEvent() {
            // given
            Post post = post(POST_ID, MEMBER_ID);
            Comment comment = comment(COMMENT_ID, MEMBER_ID, post, STAR);
            comment.delete();
            CommentEvent.Created event = new CommentEvent.Created(null);
            given(commentRepository.findByIdForAdminWithLock(COMMENT_ID)).willReturn(Optional.of(comment));
            given(postRepository.findByIdForAdminWithLock(POST_ID)).willReturn(Optional.of(post));
            given(postStatsSlots.getRandom(POST_ID)).willReturn(postStats);
            given(commentMapper.toCreatedEvent(comment)).willReturn(event);

            // when
            adminCommentService.restoreComment(COMMENT_ID);

            // then
            assertThat(comment.isDeleted()).isFalse();
            verify(postStats).addComment(STAR);
            verify(eventPublisher).publishEvent(event);
        }
    }
}
