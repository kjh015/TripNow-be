package com.traveler.post.domain.post.service;

import static com.traveler.post.testsupport.fixture.PostFixture.MEMBER_1_KEY;
import static com.traveler.post.testsupport.fixture.PostFixture.MEMBER_1_KEY_2;
import static com.traveler.post.testsupport.fixture.PostFixture.MEMBER_1_TEMP_KEY;
import static com.traveler.post.testsupport.fixture.PostFixture.MEMBER_1_TEMP_KEY_2;
import static com.traveler.post.testsupport.fixture.PostFixture.MEMBER_2_KEY;
import static com.traveler.post.testsupport.fixture.PostFixture.MEMBER_2_TEMP_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.traveler.post.domain.post.mapper.PostImageMapper;
import com.traveler.post.domain.post.support.PostImageKey;
import com.traveler.post.global.exception.PostServiceException;
import com.traveler.post.global.exception.code.PostServiceErrorCode;
import com.traveler.post.global.s3.ImageType;
import com.traveler.post.global.s3.S3Service;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;

@ExtendWith(MockitoExtension.class)
class PostImageServiceTest {

    private static final Long MEMBER_ID = 1L;

    @Mock
    private S3Service s3Service;

    @Mock
    private PostImageMapper postImageMapper;

    private PostImageService postImageService;

    @BeforeEach
    void setUp() {
        postImageService = new PostImageService(s3Service, postImageMapper, Runnable::run);
    }

    @Test
    @DisplayName("발급 키는 temp/{memberId}/로 시작한다")
    void issuesTempKey() {
        // when
        postImageService.getPresignedUrl(MEMBER_ID, "photo.png", "image/png");

        // then
        verify(s3Service).generatePresignedUrl(startsWith("temp/1/"), anyString());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                MEMBER_2_TEMP_KEY,
                MEMBER_2_KEY,
                MEMBER_1_KEY,
                "temp/1/../2/3f2b8c1e-5d4a-4e6b-9c7d-1a2b3c4d5e6f.png",
                "temp/1/x/3f2b8c1e-5d4a-4e6b-9c7d-1a2b3c4d5e6f.png",
                "temp/10/3f2b8c1e-5d4a-4e6b-9c7d-1a2b3c4d5e6f.png",
                "temp/1/3f2b8c1e-5d4a-4e6b-9c7d-1a2b3c4d5e6f.gif",
                "temp/1/3f2b8c1e-5d4a-4e6b-9c7d-1a2b3c4d5e6f.PNG",
                "temp/1/profile.png",
                "/temp/1/3f2b8c1e-5d4a-4e6b-9c7d-1a2b3c4d5e6f.png",
                "images/2026/04/27/a1b2c3d4.png"
            })
    @DisplayName("이 회원에게 발급된 임시 키 형식이 아니면 S3 호출 없이 S3_KEY_FORBIDDEN으로 실패한다")
    void rejectsKeyNotIssuedForMember(String key) {
        // when & then
        assertThatThrownBy(() -> postImageService.confirmUploads(MEMBER_ID, List.of(key)))
                .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(PostServiceErrorCode.S3_KEY_FORBIDDEN));
        verifyNoInteractions(s3Service);
    }

    @Test
    @DisplayName("거부할 키가 하나라도 있으면 어떤 키도 S3에 조회하지 않고 S3_KEY_FORBIDDEN으로 실패한다")
    void checksOwnershipOfAllKeysBeforeCallingS3() {
        // when & then
        assertThatThrownBy(
                        () -> postImageService.confirmUploads(MEMBER_ID, List.of(MEMBER_1_TEMP_KEY, MEMBER_2_TEMP_KEY)))
                .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(PostServiceErrorCode.S3_KEY_FORBIDDEN));
        verifyNoInteractions(s3Service);
    }

    @Test
    @DisplayName("같은 키가 두 번 있으면 S3 호출 없이 POST_IMAGE_DUPLICATE로 거부된다")
    void rejectsDuplicateKeys() {
        // when & then
        assertThatThrownBy(
                        () -> postImageService.confirmUploads(MEMBER_ID, List.of(MEMBER_1_TEMP_KEY, MEMBER_1_TEMP_KEY)))
                .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(PostServiceErrorCode.POST_IMAGE_DUPLICATE));
        verifyNoInteractions(s3Service);
    }

    @Test
    @DisplayName("병렬로 확정하다 다른 작업이 S3_FILE_NOT_FOUND로 먼저 실패해도 진행 중이던 복사가 끝난 뒤 그 사본까지 지우고 같은 오류로 실패한다")
    void waitsForRunningCopyBeforeRollback() throws Exception {
        // given
        ExecutorService executor = Executors.newFixedThreadPool(2);
        PostImageService parallelService = new PostImageService(s3Service, postImageMapper, executor);
        CountDownLatch failed = new CountDownLatch(1);
        given(s3Service.headObject(MEMBER_1_TEMP_KEY)).willAnswer(invocation -> {
            failed.await();
            return size(1024L);
        });
        given(s3Service.headObject(MEMBER_1_TEMP_KEY_2)).willAnswer(invocation -> {
            failed.countDown();
            throw new PostServiceException(PostServiceErrorCode.S3_FILE_NOT_FOUND);
        });

        // when & then
        try {
            assertThatThrownBy(() ->
                            parallelService.confirmUploads(MEMBER_ID, List.of(MEMBER_1_TEMP_KEY, MEMBER_1_TEMP_KEY_2)))
                    .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                            .isEqualTo(PostServiceErrorCode.S3_FILE_NOT_FOUND));
        } finally {
            executor.shutdown();
        }
        ArgumentCaptor<String> copiedKey = ArgumentCaptor.forClass(String.class);
        verify(s3Service).copyObject(eq(MEMBER_1_TEMP_KEY), copiedKey.capture());
        verify(s3Service).deleteFilesByKeys(List.of(copiedKey.getValue()));
    }

    @Test
    @DisplayName("병렬로 확정할 때 늦게 끝난 작업이 있어도 요청 순서대로 키를 돌려준다")
    void keepsRequestOrder() throws Exception {
        // given
        ExecutorService executor = Executors.newFixedThreadPool(2);
        PostImageService parallelService = new PostImageService(s3Service, postImageMapper, executor);
        CountDownLatch secondDone = new CountDownLatch(1);
        given(s3Service.headObject(MEMBER_1_TEMP_KEY)).willAnswer(invocation -> {
            secondDone.await();
            return size(1024L);
        });
        given(s3Service.headObject(MEMBER_1_TEMP_KEY_2)).willAnswer(invocation -> {
            secondDone.countDown();
            return size(1024L);
        });

        // when
        List<String> confirmed;
        try {
            confirmed = parallelService.confirmUploads(MEMBER_ID, List.of(MEMBER_1_TEMP_KEY, MEMBER_1_TEMP_KEY_2));
        } finally {
            executor.shutdown();
        }

        // then
        assertThat(confirmed.get(0)).endsWith(".png");
        assertThat(confirmed.get(1)).endsWith(".jpg");
    }

    @Test
    @DisplayName("객체가 없으면 S3_FILE_NOT_FOUND가 그대로 전파되고 복사·삭제하지 않는다")
    void rejectsNotUploadedKey() {
        // given
        given(s3Service.headObject(MEMBER_1_TEMP_KEY))
                .willThrow(new PostServiceException(PostServiceErrorCode.S3_FILE_NOT_FOUND));

        // when & then
        assertThatThrownBy(() -> postImageService.confirmUploads(MEMBER_ID, List.of(MEMBER_1_TEMP_KEY)))
                .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(PostServiceErrorCode.S3_FILE_NOT_FOUND));
        verify(s3Service, never()).copyObject(any(), any());
        verify(s3Service, never()).deleteFilesByKeys(any());
    }

    @Test
    @DisplayName("10MB 초과면 원본을 지우고 S3_FILE_TOO_LARGE로 실패한다")
    void deletesAndRejectsOversizedObject() {
        // given
        given(s3Service.headObject(MEMBER_1_TEMP_KEY)).willReturn(size(S3Service.MAX_FILE_SIZE + 1));

        // when & then
        assertThatThrownBy(() -> postImageService.confirmUploads(MEMBER_ID, List.of(MEMBER_1_TEMP_KEY)))
                .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(PostServiceErrorCode.S3_FILE_TOO_LARGE));
        verify(s3Service).deleteFilesByKeys(List.of(MEMBER_1_TEMP_KEY));
        verify(s3Service, never()).copyObject(any(), any());
    }

    @Test
    @DisplayName("정상 키는 posts/{memberId}/로 복사하고 그 키를 순서대로 돌려준다. temp/ 원본은 지우지 않는다")
    void copiesToPostPrefix() {
        // given
        given(s3Service.headObject(anyString())).willReturn(size(S3Service.MAX_FILE_SIZE));

        // when
        List<String> confirmed =
                postImageService.confirmUploads(MEMBER_ID, List.of(MEMBER_1_TEMP_KEY, MEMBER_1_TEMP_KEY_2));

        // then
        assertThat(confirmed).hasSize(2);
        assertThat(confirmed.get(0)).matches("^posts/1/[0-9a-f-]{36}\\.png$");
        assertThat(confirmed.get(1)).matches("^posts/1/[0-9a-f-]{36}\\.jpg$");
        verify(s3Service).copyObject(MEMBER_1_TEMP_KEY, confirmed.get(0));
        verify(s3Service).copyObject(MEMBER_1_TEMP_KEY_2, confirmed.get(1));
        verify(s3Service, never()).deleteFilesByKeys(any());
    }

    @Test
    @DisplayName("같은 임시 키를 다시 확정해도 다른 보관 키를 돌려준다")
    void createsNewPostKeyEveryTime() {
        // given
        given(s3Service.headObject(MEMBER_1_TEMP_KEY)).willReturn(size(1024L));

        // when & then
        assertThat(postImageService.confirmUploads(MEMBER_ID, List.of(MEMBER_1_TEMP_KEY)))
                .doesNotContainAnyElementsOf(postImageService.confirmUploads(MEMBER_ID, List.of(MEMBER_1_TEMP_KEY)));
    }

    @Test
    @DisplayName("둘째 키에서 S3_FILE_NOT_FOUND로 실패하면 첫째 키의 사본만 지우고 같은 오류로 실패한다")
    void rollsBackCopiesOnPartialFailure() {
        // given
        given(s3Service.headObject(MEMBER_1_TEMP_KEY)).willReturn(size(1024L));
        given(s3Service.headObject(MEMBER_1_TEMP_KEY_2))
                .willThrow(new PostServiceException(PostServiceErrorCode.S3_FILE_NOT_FOUND));

        // when & then
        assertThatThrownBy(() ->
                        postImageService.confirmUploads(MEMBER_ID, List.of(MEMBER_1_TEMP_KEY, MEMBER_1_TEMP_KEY_2)))
                .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(PostServiceErrorCode.S3_FILE_NOT_FOUND));
        ArgumentCaptor<String> copiedKey = ArgumentCaptor.forClass(String.class);
        verify(s3Service).copyObject(eq(MEMBER_1_TEMP_KEY), copiedKey.capture());
        verify(s3Service).deleteFilesByKeys(List.of(copiedKey.getValue()));
    }

    @Test
    @DisplayName("수정 요청에서 이미 붙은 키는 S3 호출 없이 통과하고 새 임시 키만 복사한다")
    void updatePassesAttachedKeys() {
        // given
        given(s3Service.headObject(MEMBER_1_TEMP_KEY_2)).willReturn(size(1024L));

        // when
        List<String> confirmed = postImageService.confirmUploads(
                MEMBER_ID, List.of(MEMBER_1_KEY, MEMBER_1_TEMP_KEY_2), List.of(MEMBER_1_KEY));

        // then
        assertThat(confirmed).hasSize(2).startsWith(MEMBER_1_KEY);
        verify(s3Service, times(1)).headObject(anyString());
        verify(s3Service, times(1)).copyObject(any(), any());
    }

    @Test
    @DisplayName("수정 요청에 이 게시글에 붙지 않은 본인의 posts/ 키가 있으면 S3_KEY_FORBIDDEN으로 실패한다")
    void updateRejectsPostKeyOfOtherPost() {
        // when & then
        assertThatThrownBy(() ->
                        postImageService.confirmUploads(MEMBER_ID, List.of(MEMBER_1_KEY_2), List.of(MEMBER_1_KEY)))
                .isInstanceOfSatisfying(PostServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(PostServiceErrorCode.S3_KEY_FORBIDDEN));
        verifyNoInteractions(s3Service);
    }

    @Test
    @DisplayName("수정 요청의 images가 null이면 이미지를 바꾸지 않는 요청이라 null을 돌려준다")
    void updateKeepsNullImages() {
        // when & then
        assertThat(postImageService.confirmUploads(MEMBER_ID, null, List.of(MEMBER_1_KEY)))
                .isNull();
        verifyNoInteractions(s3Service);
    }

    @Test
    @DisplayName("이미 붙어 있어 통과한 키와 중복은 복사한 키에서 뺀다")
    void findCopiedKeysExcludesCurrentKeys() {
        // when & then
        assertThat(postImageService.findCopiedKeys(
                        List.of(MEMBER_1_KEY, MEMBER_1_KEY_2, MEMBER_1_KEY_2), Set.of(MEMBER_1_KEY)))
                .containsExactly(MEMBER_1_KEY_2);
    }

    @Test
    @DisplayName("사본 삭제가 실패해도 예외를 던지지 않아 저장 실패 원인을 가리지 않는다")
    void deleteCopiesSwallowsFailure() {
        // given
        willThrow(new PostServiceException(PostServiceErrorCode.S3_DELETE_ERROR))
                .given(s3Service)
                .deleteFilesByKeys(List.of(MEMBER_1_KEY));

        // when & then
        assertThatCode(() -> postImageService.deleteCopies(List.of(MEMBER_1_KEY)))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest
    @EnumSource(ImageType.class)
    @DisplayName("발급된 키는 모든 허용 확장자에서 확정된다")
    void confirmsIssuedKeyForEveryImageType(ImageType type) {
        // given
        String key = PostImageKey.create(MEMBER_ID, type);
        given(s3Service.headObject(key)).willReturn(size(1024L));

        // when & then
        assertThat(postImageService.confirmUploads(MEMBER_ID, List.of(key)))
                .singleElement()
                .asString()
                .startsWith("posts/1/")
                .endsWith("." + type.getExtension());
    }

    private static HeadObjectResponse size(long contentLength) {
        return HeadObjectResponse.builder().contentLength(contentLength).build();
    }
}
