package com.traveler.web.domain.search.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.traveler.common.api.auth.context.UserContextHolder;
import com.traveler.common.core.auth.UserContext;
import com.traveler.common.core.response.ApiResponse;
import com.traveler.common.core.response.CursorResponse;
import com.traveler.common.core.response.PageResponse;
import com.traveler.web.domain.search.client.dto.response.PostSearchClientResponse;
import com.traveler.web.domain.search.enums.PostSortType;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * search-service contracts/PostSearchClient 계약의 스텁으로 실제 PostSearchClient를 호출해, 계약 응답이 web-api DTO로 그대로 읽히는지
 * 확인한다.
 */
class PostSearchClientContractTest extends FeignContractTestSupport {

    private static final Long MEMBER_ID = 1L;
    private static final Long POST_ID = 10L;
    private static final String TITLE = "부산 불꽃축제 후기";
    private static final Instant UPDATED_AT = Instant.parse("2026-10-02T09:00:00.123456Z");
    private static final PostSearchClientResponse.SearchDTO SEARCH_ITEM = new PostSearchClientResponse.SearchDTO(
            POST_ID, MEMBER_ID, TITLE, "FESTIVAL", "BUSAN", 4.5, 100L, 5L, 2L, 12.5, UPDATED_AT, 2L);

    @Autowired
    private PostSearchClient postSearchClient;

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
    @DisplayName("조건으로 게시글을 검색하면 페이지 단위 목록을 받는다")
    void searchReturnsPage() {
        // when
        ApiResponse<PageResponse<PostSearchClientResponse.SearchDTO>> response =
                postSearchClient.search("불꽃축제", "FESTIVAL", "BUSAN", PostSortType.LATEST, Sort.Direction.DESC, 0, 10);

        // then
        assertThat(response).usingRecursiveComparison().isEqualTo(ok(singlePage(SEARCH_ITEM)));
    }

    @Test
    @DisplayName("cursor로 피드를 조회하면 다음 cursor와 함께 목록을 받는다")
    void getFeedReturnsNextCursor() {
        // when
        ApiResponse<CursorResponse<PostSearchClientResponse.SearchDTO>> response =
                postSearchClient.getFeed("불꽃축제", null, null, PostSortType.LATEST, Sort.Direction.DESC, "cursor-1", 10);

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new CursorResponse<>(List.of(SEARCH_ITEM), "cursor-2", true)));
    }

    @Test
    @DisplayName("게시글 상세를 조회하면 본문과 통계, 이미지를 받는다")
    void getPostReturnsDetail() {
        // when
        ApiResponse<PostSearchClientResponse.DetailDTO> response = postSearchClient.getPost(POST_ID);

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new PostSearchClientResponse.DetailDTO(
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
                        List.of(new PostSearchClientResponse.ImageInfo("posts/10/firework.png", 0)),
                        2L)));
    }

    @Test
    @DisplayName("없는 게시글의 상세를 조회하면 POST404_1 예외로 바뀐다")
    void getPostFailsWhenPostNotFound() {
        // when & then
        // Spring Cloud CircuitBreaker가 FeignErrorDecoder의 예외를 NoFallbackAvailableException으로 감싼다
        assertThatThrownBy(() -> postSearchClient.getPost(999L))
                .isInstanceOf(NoFallbackAvailableException.class)
                .cause()
                .isInstanceOfSatisfying(WebApiServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(new ServiceErrorCode(404, "POST404_1", "요청한 게시물을 찾을 수 없습니다.")));
    }

    @Test
    @DisplayName("검색어로 자동완성을 요청하면 제목 목록을 받는다")
    void autocompleteReturnsTitles() {
        // when
        ApiResponse<PostSearchClientResponse.AutocompleteDTO> response = postSearchClient.autocomplete("불꽃");

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(new PostSearchClientResponse.AutocompleteDTO(List.of(TITLE, "불꽃놀이 명당"))));
    }

    @Test
    @DisplayName("내 게시글을 조회하면 Pageable이 page·size·sort 쿼리로 전달되고 페이지 단위 목록을 받는다")
    void getMyPostsReturnsPage() {
        // given
        PageRequest pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt"));

        // when
        ApiResponse<PageResponse<PostSearchClientResponse.MyDTO>> response = postSearchClient.getMyPosts(pageable);

        // then
        assertThat(response)
                .usingRecursiveComparison()
                .isEqualTo(ok(singlePage(new PostSearchClientResponse.MyDTO(
                        POST_ID, MEMBER_ID, TITLE, "FESTIVAL", "BUSAN", 4.5, 100L, 5L, 2L, 12.5, UPDATED_AT, 2L))));
    }

    private static <T> PageResponse<T> singlePage(T item) {
        return new PageResponse<>(List.of(item), 0, 10, 1L, 1, true, true);
    }
}
