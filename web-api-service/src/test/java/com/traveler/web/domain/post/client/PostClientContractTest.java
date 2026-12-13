package com.traveler.web.domain.post.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.traveler.common.api.auth.context.UserContextHolder;
import com.traveler.common.core.auth.UserContext;
import com.traveler.common.core.response.ApiResponse;
import com.traveler.web.domain.post.client.dto.request.PostClientRequest;
import com.traveler.web.domain.post.client.dto.response.PostClientResponse;
import com.traveler.web.domain.post.enums.PostCategory;
import com.traveler.web.domain.post.enums.PostRegion;
import com.traveler.web.global.exception.WebApiServiceException;
import com.traveler.web.global.feign.decoder.ServiceErrorCode;
import com.traveler.web.testsupport.FeignContractTestSupport;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.client.circuitbreaker.NoFallbackAvailableException;

/** post-service contracts/PostClient 계약의 스텁으로 실제 PostClient를 호출해, 계약 응답이 web-api DTO로 그대로 읽히는지 확인한다. */
class PostClientContractTest extends FeignContractTestSupport {

    private static final Long MEMBER_ID = 1L;
    private static final Long POST_ID = 10L;
    private static final Long OTHER_MEMBERS_POST_ID = 11L;
    private static final String TITLE = "부산 불꽃축제 후기";
    private static final String UPDATED_TITLE = "부산 불꽃축제 다녀온 후기";
    private static final String CONTENT = "광안리에서 본 불꽃축제";
    private static final String TRAVEL_PLACE = "광안리 해수욕장";
    private static final String ADDRESS = "부산 수영구 광안해변로 219";
    private static final List<String> TEMP_IMAGE_KEYS = List.of("temp/1/firework.png");
    private static final List<PostClientResponse.ImageInfo> SAVED_IMAGES =
            List.of(new PostClientResponse.ImageInfo("posts/10/firework.png", 0));
    private static final Instant CREATED_AT = Instant.parse("2026-10-01T09:00:00.123456Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-10-02T09:00:00.123456Z");
    private static final Instant DELETED_AT = Instant.parse("2026-10-03T09:00:00.123456Z");

    @Autowired
    private PostClient postClient;

    // 게이트웨이를 거친 요청처럼 사용자 정보를 두면 FeignAuthInterceptor가 계약이 요구하는 내부 헤더(X-User-Id, X-Access-Token)를 붙인다
    @BeforeEach
    void setUp() {
        UserContextHolder.setContext(UserContext.of(MEMBER_ID, List.of("ROLE_USER"), "access-token-1"));
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clear();
    }

    @Test
    @DisplayName("게시글을 작성하면 COMMON201_1과 저장된 게시글 전체를 받는다")
    void createPostReturnsSavedPost() {
        // given
        PostClientRequest.CreateDTO request = new PostClientRequest.CreateDTO(
                TITLE, CONTENT, TRAVEL_PLACE, ADDRESS, PostCategory.FESTIVAL, PostRegion.BUSAN, TEMP_IMAGE_KEYS);

        // when
        ApiResponse<PostClientResponse.CreateDTO> response = postClient.createPost(request);

        // then
        // 작성 응답은 HTTP 200에 SuccessCode.CREATED 코드를 담는다
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(new ApiResponse<>(
                        true,
                        "COMMON201_1",
                        "리소스가 성공적으로 생성되었습니다.",
                        new PostClientResponse.CreateDTO(
                                POST_ID,
                                MEMBER_ID,
                                TITLE,
                                CONTENT,
                                TRAVEL_PLACE,
                                ADDRESS,
                                "FESTIVAL",
                                "BUSAN",
                                SAVED_IMAGES,
                                CREATED_AT,
                                CREATED_AT,
                                1L)));
    }

    @Test
    @DisplayName("작성자가 게시글을 수정하면 수정된 게시글 전체를 받는다")
    void updatePostReturnsUpdatedPost() {
        // when
        ApiResponse<PostClientResponse.UpdateDTO> response = postClient.updatePost(POST_ID, updateRequest());

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new PostClientResponse.UpdateDTO(
                        POST_ID,
                        MEMBER_ID,
                        UPDATED_TITLE,
                        CONTENT,
                        TRAVEL_PLACE,
                        ADDRESS,
                        "FESTIVAL",
                        "BUSAN",
                        SAVED_IMAGES,
                        CREATED_AT,
                        UPDATED_AT,
                        2L)));
    }

    @Test
    @DisplayName("작성자가 아닌 회원이 게시글을 수정하면 AUTH403_1 예외로 바뀐다")
    void updatePostFailsWhenNotOwner() {
        // given
        PostClientRequest.UpdateDTO request = updateRequest();

        // when & then
        // Spring Cloud CircuitBreaker가 FeignErrorDecoder의 예외를 NoFallbackAvailableException으로 감싼다
        assertThatThrownBy(() -> postClient.updatePost(OTHER_MEMBERS_POST_ID, request))
                .isInstanceOf(NoFallbackAvailableException.class)
                .cause()
                .isInstanceOfSatisfying(WebApiServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(new ServiceErrorCode(403, "AUTH403_1", "해당 리소스에 접근할 권한이 없습니다.")));
    }

    @Test
    @DisplayName("작성자가 게시글을 삭제하면 게시글 ID와 삭제 시각, 버전을 받는다")
    void deletePostReturnsDeletedAt() {
        // when
        ApiResponse<PostClientResponse.DeleteDTO> response = postClient.deletePost(POST_ID);

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new PostClientResponse.DeleteDTO(POST_ID, DELETED_AT, 3L)));
    }

    @Test
    @DisplayName("이미지 업로드 URL을 요청하면 S3 업로드 URL과 임시 이미지 키를 받는다")
    void getPresignedUrlReturnsUploadUrl() {
        // when
        ApiResponse<PostClientResponse.PresignedUrlDTO> response =
                postClient.getPresignedUrl("firework.png", "image/png");

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new PostClientResponse.PresignedUrlDTO(
                        "https://tripnow-bucket.s3.ap-northeast-2.amazonaws.com/temp/1/firework.png?X-Amz-Signature=signature",
                        "temp/1/firework.png")));
    }

    private static PostClientRequest.UpdateDTO updateRequest() {
        return new PostClientRequest.UpdateDTO(
                UPDATED_TITLE,
                CONTENT,
                TRAVEL_PLACE,
                ADDRESS,
                PostCategory.FESTIVAL,
                PostRegion.BUSAN,
                TEMP_IMAGE_KEYS);
    }
}
