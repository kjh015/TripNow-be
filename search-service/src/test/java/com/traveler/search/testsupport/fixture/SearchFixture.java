package com.traveler.search.testsupport.fixture;

import com.traveler.search.domain.post.dto.message.PostSearchMessage;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** search-service 통합 테스트가 함께 쓰는 데이터. */
public final class SearchFixture {

    /**
     * 부분 갱신 메시지에 넣을 시각.
     * 부분 갱신은 ES 클라이언트가 Instant를 그대로 직렬화하는데, Spring Data ES는 소수 6자리 형식만 다시 읽는다
     * (소수 0·3·9자리는 조회 시 ConversionException). 테스트에서는 읽을 수 있는 형식으로 고정한다.
     */
    public static final Instant READABLE_TIMESTAMP = Instant.parse("2026-10-17T09:00:00.123456Z");

    // 컨테이너(ES)를 테스트 클래스끼리 공유하므로, 현재 시각에서 시작해 이전 실행·다른 테스트와 ID가 겹치지 않게 한다
    private static final AtomicLong IDS = new AtomicLong(System.currentTimeMillis());

    private SearchFixture() {}

    /** 다른 테스트와 겹치지 않는 문서 ID */
    public static long nextId() {
        return IDS.incrementAndGet();
    }

    /** 회원 1의 FOOD 게시글 생성 메시지. version이 null이면 버전 없는 예전 형식 메시지다 */
    public static PostSearchMessage.CreatedDTO postCreated(long postId, String title, Long version) {
        return postCreated(postId, 1L, "FOOD", title, version);
    }

    /** 게시글 생성 메시지. 작성자와 카테고리는 조회 조건을 확인하는 테스트에서 바꾼다 */
    public static PostSearchMessage.CreatedDTO postCreated(
            long postId, long memberId, String category, String title, Long version) {
        return new PostSearchMessage.CreatedDTO(
                postId,
                memberId,
                title,
                "본문",
                category,
                "GYEONGGI",
                "황리단길",
                "경상북도 경주시",
                READABLE_TIMESTAMP,
                List.of(new PostSearchMessage.ImageInfo("posts/" + memberId + "/a.png", 0)),
                version);
    }
}
