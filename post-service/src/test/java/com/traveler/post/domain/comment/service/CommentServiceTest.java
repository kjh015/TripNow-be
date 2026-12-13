package com.traveler.post.domain.comment.service;

import static com.traveler.post.testsupport.fixture.CommentFixture.comment;
import static com.traveler.post.testsupport.fixture.PostFixture.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.traveler.common.core.code.ErrorCode;
import com.traveler.post.domain.comment.dto.event.CommentEvent;
import com.traveler.post.domain.comment.dto.message.CommentMessage;
import com.traveler.post.domain.comment.dto.request.CommentRequest;
import com.traveler.post.domain.comment.entity.Comment;
import com.traveler.post.domain.comment.mapper.CommentMapper;
import com.traveler.post.domain.comment.repository.CommentRepository;
import com.traveler.post.domain.post.entity.Post;
import com.traveler.post.domain.post.entity.PostStats;
import com.traveler.post.domain.post.repository.PostRepository;
import com.traveler.post.domain.post.support.PostStatsSlots;
import com.traveler.post.global.exception.PostServiceException;
import com.traveler.post.global.exception.code.PostServiceErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;

@ExtendWith(MockitoExtension.class)
class CommentServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long OTHER_MEMBER_ID = 2L;
    private static final Long POST_ID = 10L;
    private static final Long OTHER_POST_ID = 20L;
    private static final Long COMMENT_ID = 100L;
    private static final int STAR = 4;
    private static final int NEW_STAR = 2;
    private static final int LIMIT = 50;

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private PostRepository postRepository;

    @Mock
    private PostStatsSlots postStatsSlots;

    @Mock
    private CommentMapper commentMapper;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private PostStats postStats;

    @InjectMocks
    private CommentService commentService;

    @Nested
    @DisplayName("댓글 작성")
    class CreateComment {

        private final CommentRequest.CreateDTO request = new CommentRequest.CreateDTO(POST_ID, "댓글", STAR);

        @Test
        @DisplayName("게시글이 없으면 POST_NOT_FOUND로 실패하고 저장·통계·이벤트가 없다")
        void createFailsWhenPostNotFound() {
            // given
            given(postRepository.existsById(POST_ID)).willReturn(false);

            // when & then
            assertThatThrownBy(() -> commentService.createComment(MEMBER_ID, request))
                    .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                            .isEqualTo(PostServiceErrorCode.POST_NOT_FOUND));
            verify(commentRepository, never()).save(any());
            verify(postStatsSlots, never()).getRandom(any());
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("게시글이 있으면 댓글을 저장하고 통계 슬롯에 별점을 더한 뒤 생성 이벤트를 발행한다")
        void createSavesCommentAddsStarAndPublishesEvent() {
            // given
            Post post = post(POST_ID, MEMBER_ID);
            Comment comment = comment(COMMENT_ID, MEMBER_ID, post, STAR);
            CommentEvent.Created event = new CommentEvent.Created(null);
            given(postRepository.existsById(POST_ID)).willReturn(true);
            given(postRepository.getReferenceById(POST_ID)).willReturn(post);
            given(commentMapper.toCreateEntity(request, post, MEMBER_ID)).willReturn(comment);
            given(commentRepository.save(comment)).willReturn(comment);
            given(postStatsSlots.getRandom(POST_ID)).willReturn(postStats);
            given(commentMapper.toCreatedEvent(comment)).willReturn(event);

            // when
            commentService.createComment(MEMBER_ID, request);

            // then
            verify(commentRepository).save(comment);
            verify(postStats).addComment(STAR);
            verify(eventPublisher).publishEvent(event);
        }
    }

    @Nested
    @DisplayName("댓글 수정")
    class UpdateComment {

        private final CommentRequest.UpdateDTO request = new CommentRequest.UpdateDTO("바뀐 댓글", NEW_STAR);

        @Test
        @DisplayName("댓글이 없으면 COMMENT_NOT_FOUND로 실패한다")
        void updateFailsWhenCommentNotFound() {
            // given
            given(commentRepository.findByIdWithLock(COMMENT_ID)).willReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> commentService.updateComment(COMMENT_ID, MEMBER_ID, request))
                    .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                            .isEqualTo(PostServiceErrorCode.COMMENT_NOT_FOUND));
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("작성자가 아니면 FORBIDDEN으로 실패하고 댓글·통계·이벤트가 바뀌지 않는다")
        void updateFailsWhenNotOwner() {
            // given
            Comment comment = comment(COMMENT_ID, MEMBER_ID, post(POST_ID, MEMBER_ID), STAR);
            given(commentRepository.findByIdWithLock(COMMENT_ID)).willReturn(Optional.of(comment));

            // when & then
            assertThatThrownBy(() -> commentService.updateComment(COMMENT_ID, OTHER_MEMBER_ID, request))
                    .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                            .isEqualTo(ErrorCode.FORBIDDEN));
            assertThat(comment.getStar()).isEqualTo(STAR);
            verify(postStatsSlots, never()).getRandom(any());
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("게시글이 삭제됐으면 POST_NOT_FOUND로 실패하고 댓글·통계·이벤트가 바뀌지 않는다")
        void updateFailsWhenPostDeleted() {
            // given
            Comment comment = comment(COMMENT_ID, MEMBER_ID, post(POST_ID, MEMBER_ID), STAR);
            given(commentRepository.findByIdWithLock(COMMENT_ID)).willReturn(Optional.of(comment));
            given(postRepository.existsById(POST_ID)).willReturn(false);

            // when & then
            assertThatThrownBy(() -> commentService.updateComment(COMMENT_ID, MEMBER_ID, request))
                    .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                            .isEqualTo(PostServiceErrorCode.POST_NOT_FOUND));
            assertThat(comment.getStar()).isEqualTo(STAR);
            verify(postStatsSlots, never()).getRandom(any());
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("작성자가 수정하면 내용과 별점을 바꾸고 통계 슬롯의 별점을 옮긴 뒤 수정 이벤트를 발행한다")
        void updateChangesCommentAndStatsAndPublishesEvent() {
            // given
            Comment comment = comment(COMMENT_ID, MEMBER_ID, post(POST_ID, MEMBER_ID), STAR);
            CommentEvent.Updated event = new CommentEvent.Updated(null, POST_ID);
            given(commentRepository.findByIdWithLock(COMMENT_ID)).willReturn(Optional.of(comment));
            given(postRepository.existsById(POST_ID)).willReturn(true);
            given(postStatsSlots.getRandom(POST_ID)).willReturn(postStats);
            given(commentMapper.toUpdatedEvent(comment)).willReturn(event);

            // when
            commentService.updateComment(COMMENT_ID, MEMBER_ID, request);

            // then
            assertThat(comment.getContent()).isEqualTo("바뀐 댓글");
            assertThat(comment.getStar()).isEqualTo(NEW_STAR);
            verify(postStats).updateCommentStar(STAR, NEW_STAR);
            verify(eventPublisher).publishEvent(event);
        }
    }

    @Nested
    @DisplayName("댓글 삭제")
    class DeleteComment {

        @Test
        @DisplayName("작성자가 아니면 FORBIDDEN으로 실패하고 댓글·통계·이벤트가 바뀌지 않는다")
        void deleteFailsWhenNotOwner() {
            // given
            Comment comment = comment(COMMENT_ID, MEMBER_ID, post(POST_ID, MEMBER_ID), STAR);
            given(commentRepository.findByIdWithLock(COMMENT_ID)).willReturn(Optional.of(comment));

            // when & then
            assertThatThrownBy(() -> commentService.deleteComment(COMMENT_ID, OTHER_MEMBER_ID))
                    .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                            .isEqualTo(ErrorCode.FORBIDDEN));
            assertThat(comment.isDeleted()).isFalse();
            verify(postStatsSlots, never()).getRandom(any());
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("작성자가 삭제하면 댓글을 삭제 상태로 바꾸고 통계 슬롯에서 별점을 뺀 뒤 삭제 이벤트를 발행한다")
        void deleteMarksDeletedAndRemovesStarAndPublishesEvent() {
            // given
            Comment comment = comment(COMMENT_ID, MEMBER_ID, post(POST_ID, MEMBER_ID), STAR);
            CommentEvent.Deleted event = new CommentEvent.Deleted(null, POST_ID);
            given(commentRepository.findByIdWithLock(COMMENT_ID)).willReturn(Optional.of(comment));
            given(postRepository.existsById(POST_ID)).willReturn(true);
            given(postStatsSlots.getRandom(POST_ID)).willReturn(postStats);
            given(commentMapper.toDeletedEvent(comment)).willReturn(event);

            // when
            commentService.deleteComment(COMMENT_ID, MEMBER_ID);

            // then
            assertThat(comment.isDeleted()).isTrue();
            verify(postStats).removeComment(STAR);
            verify(eventPublisher).publishEvent(event);
        }
    }

    @Nested
    @DisplayName("탈퇴 회원 댓글 정리")
    class DeleteByMember {

        @Test
        @DisplayName("정리할 댓글이 없으면 0을 반환하고 삭제·통계·이벤트가 없다")
        void deleteByMemberReturnsZeroWhenNoComments() {
            // given
            given(commentRepository.findByMemberIdOrderByIdAsc(MEMBER_ID, Limit.of(LIMIT)))
                    .willReturn(List.of());

            // when
            int deleted = commentService.deleteByMember(MEMBER_ID, LIMIT);

            // then
            assertThat(deleted).isZero();
            verify(commentRepository, never()).softDeleteAll(any(), any());
            verify(postStatsSlots, never()).getRandom(any());
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("댓글이 있으면 모두 소프트 삭제하고 게시글 ID 순으로 게시글마다 통계를 한 번씩 빼고 묶음 삭제 이벤트를 발행한다")
        void deleteByMemberSoftDeletesAndUpdatesStatsPerPostInPostIdOrder() {
            // given
            Post post = post(POST_ID, OTHER_MEMBER_ID);
            Post otherPost = post(OTHER_POST_ID, OTHER_MEMBER_ID);
            Comment first = comment(101L, MEMBER_ID, otherPost, 5);
            Comment second = comment(102L, MEMBER_ID, post, 4);
            Comment third = comment(103L, MEMBER_ID, otherPost, 3);
            PostStats otherPostStats = mock(PostStats.class);
            CommentEvent.BatchDeleted event =
                    new CommentEvent.BatchDeleted(new CommentMessage.BatchDeletedDTO(POST_ID, List.of(102L)));
            CommentEvent.BatchDeleted otherEvent = new CommentEvent.BatchDeleted(
                    new CommentMessage.BatchDeletedDTO(OTHER_POST_ID, List.of(101L, 103L)));
            given(commentRepository.findByMemberIdOrderByIdAsc(MEMBER_ID, Limit.of(LIMIT)))
                    .willReturn(List.of(first, second, third));
            given(postStatsSlots.getRandom(POST_ID)).willReturn(postStats);
            given(postStatsSlots.getRandom(OTHER_POST_ID)).willReturn(otherPostStats);
            given(commentMapper.toBatchDeletedEvent(POST_ID, List.of(second))).willReturn(event);
            given(commentMapper.toBatchDeletedEvent(OTHER_POST_ID, List.of(first, third)))
                    .willReturn(otherEvent);

            // when
            int deleted = commentService.deleteByMember(MEMBER_ID, LIMIT);

            // then
            assertThat(deleted).isEqualTo(3);
            verify(commentRepository).softDeleteAll(eq(List.of(101L, 102L, 103L)), any(Instant.class));
            // 교착을 막으려고 슬롯을 게시글 ID 순으로 잠근다
            InOrder slotOrder = inOrder(postStatsSlots);
            slotOrder.verify(postStatsSlots).getRandom(POST_ID);
            slotOrder.verify(postStatsSlots).getRandom(OTHER_POST_ID);
            verify(postStats).removeComments(1, 4);
            verify(otherPostStats).removeComments(2, 8);
            verify(eventPublisher).publishEvent(event);
            verify(eventPublisher).publishEvent(otherEvent);
        }
    }

    @Nested
    @DisplayName("댓글 영구 삭제 배치")
    class DeleteBatch {

        @Test
        @DisplayName("빈 목록이면 영구 삭제 쿼리를 실행하지 않는다")
        void deleteBatchDoesNothingWhenEmpty() {
            // when
            commentService.deleteBatch(List.of());

            // then
            verify(commentRepository, never()).hardDeleteCommentsByIds(any());
        }

        @Test
        @DisplayName("ID 목록이 있으면 그 목록으로 영구 삭제한다")
        void deleteBatchHardDeletesGivenIds() {
            // when
            commentService.deleteBatch(List.of(COMMENT_ID, 101L));

            // then
            verify(commentRepository).hardDeleteCommentsByIds(List.of(COMMENT_ID, 101L));
        }
    }
}
