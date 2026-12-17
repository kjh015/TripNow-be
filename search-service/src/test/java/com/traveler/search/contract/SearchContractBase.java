package com.traveler.search.contract;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.common.api.auth.interceptor.AuthorizationInterceptor;
import com.traveler.common.api.auth.interceptor.UserContextInterceptor;
import com.traveler.common.api.auth.resolver.LoginUserArgumentResolver;
import com.traveler.common.core.response.CursorResponse;
import com.traveler.common.core.response.PageResponse;
import com.traveler.search.domain.post.controller.PostSearchController;
import com.traveler.search.domain.post.dto.request.PostSearchRequest;
import com.traveler.search.domain.post.dto.response.PostSearchResponse;
import com.traveler.search.domain.post.enums.PostSortType;
import com.traveler.search.domain.post.service.PostSearchQueryService;
import com.traveler.search.global.exception.SearchServiceException;
import com.traveler.search.global.exception.code.SearchServiceErrorCode;
import com.traveler.search.global.handler.SearchServiceExceptionAdvice;
import io.restassured.module.mockmvc.RestAssuredMockMvc;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * contracts/PostSearchClient 계약(web-api PostSearchClient)의 제공자 검증 기반 클래스. Spring Cloud Contract가 계약마다 이 클래스를 상속한 검증
 * 테스트(PostSearchClientTest)를 만든다. 실제 Controller·ExceptionAdvice와 게이트웨이 내부 헤더를 읽는 인터셉터를 올리고, Service는 mock으로 계약의
 * 요청 값에만 계약의 응답 값을 돌려준다. 요청 DTO·Pageable 기대값을 정확히 스텁해, 쿼리 파라미터가 같은 값으로 읽히는지도 함께 확인한다.
 */
@JsonTest
abstract class SearchContractBase {

    private static final Long MEMBER_ID = 1L;
    private static final Long POST_ID = 10L;
    private static final String TITLE = "부산 불꽃축제 후기";
    private static final Instant UPDATED_AT = Instant.parse("2026-10-02T09:00:00.123456Z");

    // standaloneSetup의 기본 변환기는 Boot 설정을 쓰지 않아 날짜를 배열로 쓴다. 운영과 같은 Boot ObjectMapper를 넣는다
    @Autowired
    private ObjectMapper objectMapper;

    private final PostSearchQueryService postSearchQueryService = mock(PostSearchQueryService.class);

    @BeforeEach
    void setUp() {
        stubLists();
        stubSingles();
        RestAssuredMockMvc.standaloneSetup(
                MockMvcBuilders.standaloneSetup(new PostSearchController(postSearchQueryService))
                        .setControllerAdvice(new SearchServiceExceptionAdvice())
                        .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                        // 운영에서는 Boot(SpringDataWebAutoConfiguration)가 Pageable 리졸버를 등록한다. standaloneSetup은 직접 올린다
                        .setCustomArgumentResolvers(
                                new LoginUserArgumentResolver(), new PageableHandlerMethodArgumentResolver())
                        // AuthWebConfig와 같은 순서: 내부 헤더로 사용자 정보를 만든 뒤 @RequireAuth를 검사한다
                        .addInterceptors(new UserContextInterceptor(), new AuthorizationInterceptor()));
    }

    private void stubLists() {
        given(postSearchQueryService.search(new PostSearchRequest.SearchDTO(
                        "불꽃축제", "FESTIVAL", "BUSAN", PostSortType.LATEST, Sort.Direction.DESC, 0, 10)))
                .willReturn(singlePage(searchItem()));
        given(postSearchQueryService.getFeed(new PostSearchRequest.FeedDTO(
                        "불꽃축제", null, null, PostSortType.LATEST, Sort.Direction.DESC, "cursor-1", 10)))
                .willReturn(new CursorResponse<>(List.of(searchItem()), "cursor-2", true));
        given(postSearchQueryService.getMyPosts(
                        MEMBER_ID, PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt"))))
                .willReturn(singlePage(new PostSearchResponse.MyDTO(
                        POST_ID, MEMBER_ID, TITLE, "FESTIVAL", "BUSAN", 4.5, 100L, 5L, 2L, 12.5, UPDATED_AT, 2L)));
    }

    private void stubSingles() {
        given(postSearchQueryService.getPostDetail(POST_ID))
                .willReturn(new PostSearchResponse.DetailDTO(
                        POST_ID,
                        MEMBER_ID,
                        TITLE,
                        "광안리에서 본 불꽃축제",
                        "광안리 해수욕장",
                        "부산 수영구 광안해변로 219",
                        "FESTIVAL",
                        "BUSAN",
                        4.5,
                        100L,
                        5L,
                        2L,
                        UPDATED_AT,
                        List.of(new PostSearchResponse.ImageInfo("posts/10/firework.png", 0)),
                        2L));
        given(postSearchQueryService.getPostDetail(999L))
                .willThrow(new SearchServiceException(SearchServiceErrorCode.POST_NOT_FOUND));
        given(postSearchQueryService.autocomplete("불꽃"))
                .willReturn(new PostSearchResponse.AutocompleteDTO(List.of(TITLE, "불꽃놀이 명당")));
    }

    private static PostSearchResponse.SearchDTO searchItem() {
        return new PostSearchResponse.SearchDTO(
                POST_ID, MEMBER_ID, TITLE, "FESTIVAL", "BUSAN", 4.5, 100L, 5L, 2L, 12.5, UPDATED_AT, 2L);
    }

    private static <T> PageResponse<T> singlePage(T item) {
        return new PageResponse<>(List.of(item), 0, 10, 1L, 1, true, true);
    }
}
