package com.traveler.post.integration.useractivity.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.post.domain.post.repository.PostStatsSyncRepository;
import com.traveler.post.integration.useractivity.dto.message.UserActivityMessage;
import com.traveler.post.testsupport.KafkaContracts;
import java.time.Duration;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.kafka.support.Acknowledgment;

/**
 * user-activity-service.sink.events 소비자 계약. Consumer는 DTO를 Service로 넘기지 않고 게시글 ID로 조회수를 올리므로, DTO는 Consumer와 같은
 * ObjectMapper로 직접 읽어 확인하고 Consumer는 저장소 호출 인자로 확인한다.
 */
@JsonTest
@ExtendWith(MockitoExtension.class)
class SinkEventsConsumerContractTest {

    private static final String TOPIC = "user-activity-service.sink.events";
    private static final String EVENT_ID = "POST_VIEWED:trace-1";
    private static final Long POST_ID = 10L;
    private static final Duration IDEMPOTENCY_TTL = Duration.ofMinutes(10);

    @Autowired
    private ObjectMapper objectMapper;

    @Mock
    private PostStatsSyncRepository postStatsSyncRepository;

    @Mock
    private Acknowledgment ack;

    private UserActivityEventConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new UserActivityEventConsumer(postStatsSyncRepository, objectMapper);
    }

    static Stream<String> contractEventTypes() {
        return KafkaContracts.eventTypes(TOPIC).stream().sorted();
    }

    @Test
    @DisplayName("POST_VIEWED 계약 파일은 게시글 ID가 채워진 조회 DTO로 읽힌다")
    void postViewedContractIsReadAsPostViewedDto() throws Exception {
        // given
        String payload = KafkaContracts.read(TOPIC, "POST_VIEWED");
        UserActivityMessage.PostViewedDTO expected = new UserActivityMessage.PostViewedDTO(POST_ID);

        // when
        UserActivityMessage.PostViewedDTO dto =
                objectMapper.readValue(payload, UserActivityMessage.PostViewedDTO.class);

        // then
        assertThat(dto).usingRecursiveComparison().isEqualTo(expected);
    }

    @Test
    @DisplayName("POST_VIEWED 계약 파일을 받으면 그 게시글의 조회수를 event-id 기준으로 한 번 올린다")
    void postViewedContractIncrementsViewCount() {
        // given
        String payload = KafkaContracts.read(TOPIC, "POST_VIEWED");

        // when
        consumer.consume(payload, "POST_VIEWED", null, EVENT_ID, ack);

        // then
        verify(postStatsSyncRepository).incrementViewCountIfFirst(EVENT_ID, POST_ID, IDEMPOTENCY_TTL);
    }

    @ParameterizedTest(name = "{0} 계약 파일은 지원하는 이벤트 타입으로 처리된다")
    @MethodSource("contractEventTypes")
    void everyContractIsSupported(String eventType) {
        // given
        String payload = KafkaContracts.read(TOPIC, eventType);

        // when
        consumer.consume(payload, eventType, null, EVENT_ID, ack);

        // then
        assertThat(mockingDetails(postStatsSyncRepository).getInvocations()).hasSize(1);
        verify(ack).acknowledge();
    }
}
