package com.traveler.post.domain.post.service;

import static com.traveler.post.testsupport.fixture.PostFixture.MEMBER_1_KEY;
import static com.traveler.post.testsupport.fixture.PostFixture.MEMBER_1_KEY_2;
import static com.traveler.post.testsupport.fixture.PostFixture.post;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.traveler.common.support.logging.audit.AuditLogger;
import com.traveler.post.domain.post.dto.event.PostEvent;
import com.traveler.post.domain.post.entity.Post;
import com.traveler.post.domain.post.mapper.AdminPostMapper;
import com.traveler.post.domain.post.mapper.PostMapper;
import com.traveler.post.domain.post.repository.PostRepository;
import com.traveler.post.domain.post.support.PostHardDeleter;
import com.traveler.post.domain.post.support.PostStatsSlots;
import com.traveler.post.global.exception.PostServiceException;
import com.traveler.post.global.exception.code.PostServiceErrorCode;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

/** 관리자 게시글 상태 전이의 분기를 확인한다. 이벤트에 싣는 본문 버전은 {@link PostVersionEventTest}가 맡는다. */
@ExtendWith(MockitoExtension.class)
class AdminPostServiceTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long POST_ID = 10L;

    @Mock
    private PostRepository postRepository;

    @Mock
    private PostStatsSlots postStatsSlots;

    @Mock
    private PostHardDeleter postHardDeleter;

    @Mock
    private AdminPostMapper adminPostMapper;

    @Mock
    private PostMapper postMapper;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private AdminPostService adminPostService;

    @BeforeEach
    void setUp() {
        // AuditLogger는 로그만 남기는 구체 클래스라 실제 객체를 쓴다
        adminPostService = new AdminPostService(
                postRepository,
                postStatsSlots,
                postHardDeleter,
                adminPostMapper,
                postMapper,
                eventPublisher,
                new AuditLogger());
    }

    @Nested
    @DisplayName("관리자 게시글 삭제")
    class DeletePost {

        @Test
        @DisplayName("게시글이 없으면 POST_NOT_FOUND로 실패한다")
        void deleteFailsWhenPostNotFound() {
            // given
            given(postRepository.findByIdForAdminWithLock(POST_ID)).willReturn(Optional.empty());

            // when & then
            assertThatThrownBy(() -> adminPostService.deletePost(POST_ID))
                    .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                            .isEqualTo(PostServiceErrorCode.POST_NOT_FOUND));
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("이미 삭제된 게시글이면 POST_ALREADY_DELETED로 실패하고 삭제 이벤트를 발행하지 않는다")
        void deleteFailsWhenAlreadyDeleted() {
            // given
            Post post = post(POST_ID, MEMBER_ID);
            post.delete();
            long versionBefore = post.getContentVersion();
            given(postRepository.findByIdForAdminWithLock(POST_ID)).willReturn(Optional.of(post));

            // when & then
            assertThatThrownBy(() -> adminPostService.deletePost(POST_ID))
                    .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                            .isEqualTo(PostServiceErrorCode.POST_ALREADY_DELETED));
            assertThat(post.getContentVersion()).isEqualTo(versionBefore);
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("삭제되지 않은 게시글이면 삭제 상태로 바꾸고 삭제 이벤트를 발행한다")
        void deleteMarksDeletedAndPublishesEvent() {
            // given
            Post post = post(POST_ID, MEMBER_ID);
            PostEvent.Deleted event = new PostEvent.Deleted(null);
            given(postRepository.findByIdForAdminWithLock(POST_ID)).willReturn(Optional.of(post));
            given(postMapper.toDeletedEvent(post)).willReturn(event);

            // when
            adminPostService.deletePost(POST_ID);

            // then
            assertThat(post.isDeleted()).isTrue();
            verify(eventPublisher).publishEvent(event);
        }
    }

    @Nested
    @DisplayName("관리자 게시글 복구")
    class RestorePost {

        @Test
        @DisplayName("삭제되지 않은 게시글이면 POST_NOT_DELETED로 실패하고 복구 이벤트를 발행하지 않는다")
        void restoreFailsWhenNotDeleted() {
            // given
            Post post = post(POST_ID, MEMBER_ID);
            given(postRepository.findByIdForAdminWithLock(POST_ID)).willReturn(Optional.of(post));

            // when & then
            assertThatThrownBy(() -> adminPostService.restorePost(POST_ID))
                    .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                            .isEqualTo(PostServiceErrorCode.POST_NOT_DELETED));
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("삭제된 게시글이면 복구하고 재색인용 복구 이벤트를 발행한다")
        void restoreRestoresAndPublishesEvent() {
            // given
            Post post = post(POST_ID, MEMBER_ID);
            post.delete();
            PostEvent.Restored event = new PostEvent.Restored(null);
            given(postRepository.findByIdForAdminWithLock(POST_ID)).willReturn(Optional.of(post));
            given(postMapper.toRestoredEvent(post)).willReturn(event);

            // when
            adminPostService.restorePost(POST_ID);

            // then
            assertThat(post.isDeleted()).isFalse();
            verify(eventPublisher).publishEvent(event);
        }
    }

    @Nested
    @DisplayName("관리자 게시글 영구 삭제")
    class PermanentlyDeletePost {

        @Test
        @DisplayName("소프트 삭제되지 않은 게시글이면 먼저 소프트 삭제해 삭제 이벤트를 발행한 뒤 영구 삭제한다")
        void permanentDeleteSoftDeletesFirstWhenActive() {
            // given
            Post post = post(POST_ID, MEMBER_ID);
            PostEvent.Deleted event = new PostEvent.Deleted(null);
            given(postRepository.findByIdForAdminWithLock(POST_ID)).willReturn(Optional.of(post));
            given(postMapper.toDeletedEvent(post)).willReturn(event);
            given(postHardDeleter.hardDelete(List.of(POST_ID))).willReturn(List.of());

            // when
            adminPostService.permanentlyDeletePost(POST_ID);

            // then
            assertThat(post.isDeleted()).isTrue();
            InOrder order = inOrder(eventPublisher, postHardDeleter);
            order.verify(eventPublisher).publishEvent(event);
            order.verify(postHardDeleter).hardDelete(List.of(POST_ID));
        }

        @Test
        @DisplayName("이미 소프트 삭제되고 이미지가 없는 게시글이면 삭제·이미지 삭제 이벤트 없이 영구 삭제한다")
        void permanentDeletePublishesNothingWhenAlreadyDeletedWithoutImages() {
            // given
            Post post = post(POST_ID, MEMBER_ID);
            post.delete();
            given(postRepository.findByIdForAdminWithLock(POST_ID)).willReturn(Optional.of(post));
            given(postHardDeleter.hardDelete(List.of(POST_ID))).willReturn(List.of());

            // when
            adminPostService.permanentlyDeletePost(POST_ID);

            // then
            verify(postHardDeleter).hardDelete(List.of(POST_ID));
            verify(postMapper, never()).toDeletedEvent(any());
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("영구 삭제한 게시글에 이미지 키가 있으면 그 키로 이미지 삭제 이벤트를 발행한다")
        void permanentDeletePublishesImageDeleteEventWhenImagesExist() {
            // given
            Post post = post(POST_ID, MEMBER_ID);
            post.delete();
            List<String> imageKeys = List.of(MEMBER_1_KEY, MEMBER_1_KEY_2);
            PostEvent.ImagesDelete event = new PostEvent.ImagesDelete(null);
            given(postRepository.findByIdForAdminWithLock(POST_ID)).willReturn(Optional.of(post));
            given(postHardDeleter.hardDelete(List.of(POST_ID))).willReturn(imageKeys);
            given(postMapper.toImageDeleteEvent(POST_ID, imageKeys)).willReturn(event);

            // when
            adminPostService.permanentlyDeletePost(POST_ID);

            // then
            verify(eventPublisher).publishEvent(event);
        }
    }
}
