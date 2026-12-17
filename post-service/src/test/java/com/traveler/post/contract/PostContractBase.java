package com.traveler.post.contract;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.common.api.auth.interceptor.AuthorizationInterceptor;
import com.traveler.common.api.auth.interceptor.UserContextInterceptor;
import com.traveler.common.api.auth.resolver.LoginUserArgumentResolver;
import com.traveler.common.core.code.ErrorCode;
import com.traveler.post.domain.post.controller.PostController;
import com.traveler.post.domain.post.controller.PostImageController;
import com.traveler.post.domain.post.dto.request.PostRequest;
import com.traveler.post.domain.post.dto.response.PostImageResponse;
import com.traveler.post.domain.post.dto.response.PostResponse;
import com.traveler.post.domain.post.enums.Category;
import com.traveler.post.domain.post.enums.Region;
import com.traveler.post.domain.post.facade.PostFacade;
import com.traveler.post.domain.post.service.PostImageService;
import com.traveler.post.global.exception.PostServiceException;
import com.traveler.post.global.handler.PostServiceExceptionAdvice;
import io.restassured.module.mockmvc.RestAssuredMockMvc;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * contracts/PostClient 계약(web-api PostClient)의 제공자 검증 기반 클래스. Spring Cloud Contract가 계약마다 이 클래스를 상속한 검증
 * 테스트(PostClientTest)를 만든다. 실제 Controller·ExceptionAdvice와 게이트웨이 내부 헤더를 읽는 인터셉터를 올리고, Facade·Service는 mock으로
 * 계약의 요청 값에만 계약의 응답 값을 돌려준다. 요청 DTO 기대값을 정확히 스텁해, 요청 JSON이 같은 DTO로 읽히는지도 함께 확인한다.
 */
@JsonTest
abstract class PostContractBase {

    private static final Long MEMBER_ID = 1L;
    private static final Long POST_ID = 10L;
    private static final Long OTHER_MEMBERS_POST_ID = 11L;
    private static final String TITLE = "부산 불꽃축제 후기";
    private static final String UPDATED_TITLE = "부산 불꽃축제 다녀온 후기";
    private static final String CONTENT = "광안리에서 본 불꽃축제";
    private static final String TRAVEL_PLACE = "광안리 해수욕장";
    private static final String ADDRESS = "부산 수영구 광안해변로 219";
    private static final List<String> TEMP_IMAGE_KEYS = List.of("temp/1/firework.png");
    private static final List<PostResponse.ImageInfo> SAVED_IMAGES =
            List.of(new PostResponse.ImageInfo("posts/10/firework.png", 0));
    private static final Instant CREATED_AT = Instant.parse("2026-10-01T09:00:00.123456Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-10-02T09:00:00.123456Z");
    private static final Instant DELETED_AT = Instant.parse("2026-10-03T09:00:00.123456Z");

    // standaloneSetup의 기본 변환기는 Boot 설정을 쓰지 않아 날짜를 배열로 쓴다. 운영과 같은 Boot ObjectMapper를 넣는다
    @Autowired
    private ObjectMapper objectMapper;

    private final PostFacade postFacade = mock(PostFacade.class);
    private final PostImageService postImageService = mock(PostImageService.class);

    @BeforeEach
    void setUp() {
        stubPosts();
        stubImages();
        RestAssuredMockMvc.standaloneSetup(MockMvcBuilders.standaloneSetup(
                        new PostController(postFacade), new PostImageController(postImageService))
                .setControllerAdvice(new PostServiceExceptionAdvice())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .setCustomArgumentResolvers(new LoginUserArgumentResolver())
                // AuthWebConfig와 같은 순서: 내부 헤더로 사용자 정보를 만든 뒤 @RequireAuth를 검사한다
                .addInterceptors(new UserContextInterceptor(), new AuthorizationInterceptor()));
    }

    private void stubPosts() {
        given(postFacade.createPost(
                        MEMBER_ID,
                        new PostRequest.CreateDTO(
                                TITLE,
                                CONTENT,
                                TRAVEL_PLACE,
                                ADDRESS,
                                Category.FESTIVAL,
                                Region.BUSAN,
                                TEMP_IMAGE_KEYS)))
                .willReturn(new PostResponse.CreateDTO(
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
                        1L));
        PostRequest.UpdateDTO update = new PostRequest.UpdateDTO(
                UPDATED_TITLE, CONTENT, TRAVEL_PLACE, ADDRESS, Category.FESTIVAL, Region.BUSAN, TEMP_IMAGE_KEYS);
        given(postFacade.updatePost(POST_ID, MEMBER_ID, update))
                .willReturn(new PostResponse.UpdateDTO(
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
                        2L));
        given(postFacade.updatePost(OTHER_MEMBERS_POST_ID, MEMBER_ID, update))
                .willThrow(new PostServiceException(ErrorCode.FORBIDDEN));
        given(postFacade.deletePost(POST_ID, MEMBER_ID))
                .willReturn(new PostResponse.DeleteDTO(POST_ID, DELETED_AT, 3L));
    }

    private void stubImages() {
        given(postImageService.getPresignedUrl(MEMBER_ID, "firework.png", "image/png"))
                .willReturn(new PostImageResponse.PresignedUrlDTO(
                        "https://tripnow-bucket.s3.ap-northeast-2.amazonaws.com/temp/1/firework.png?X-Amz-Signature=signature",
                        "temp/1/firework.png"));
    }
}
