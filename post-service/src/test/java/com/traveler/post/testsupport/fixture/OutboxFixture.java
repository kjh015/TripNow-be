package com.traveler.post.testsupport.fixture;

import com.traveler.post.global.outbox.entity.Outbox;
import com.traveler.post.global.outbox.enums.OutboxStatus;
import java.time.Instant;
import java.util.UUID;

/** post-service 테스트가 함께 쓰는 Outbox 행 데이터. */
public final class OutboxFixture {

    private OutboxFixture() {}

    /** 재시도 대상 조회 조건(상태, 재시도 횟수, 재시도 시각)만 정한 Outbox 행. 이벤트 ID는 매번 새로 만든다. */
    public static Outbox outbox(OutboxStatus status, int retryCount, Instant nextRetryAt) {
        return Outbox.builder()
                .eventId(UUID.randomUUID().toString())
                .aggregateType("POST")
                .aggregateId(1L)
                .eventType("CREATED")
                .topic("test-topic")
                .payload("{}")
                .status(status)
                .retryCount(retryCount)
                .nextRetryAt(nextRetryAt)
                .build();
    }
}
