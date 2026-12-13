package com.traveler.post.domain.like.dto.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.post.domain.like.enums.LikeEventType;
import com.traveler.post.testsupport.KafkaContracts;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;

/** post-service.like.events 생산자 계약. Outbox가 쓰는 objectMapper.writeValueAsString(DTO)와 같은 방식으로 직렬화한다. */
@JsonTest
class LikeEventsProducerContractTest {

    private static final String TOPIC = "post-service.like.events";
    private static final String TOPIC_KEY = "like-events";

    private static final Long LIKE_ID = 30L;
    private static final Long OTHER_LIKE_ID = 31L;
    private static final Long POST_ID = 10L;
    private static final Long MEMBER_ID = 2L;
    private static final Instant CREATED_AT = Instant.parse("2026-10-01T09:00:00.123456Z");

    @Autowired
    private ObjectMapper objectMapper;

    static Stream<Arguments> messages() {
        return Stream.of(
                arguments("ADDED", new LikeMessage.AddedDTO(LIKE_ID, POST_ID, MEMBER_ID, CREATED_AT)),
                arguments("REMOVED", new LikeMessage.RemovedDTO(LIKE_ID)),
                arguments("BATCH_REMOVED", new LikeMessage.BatchRemovedDTO(POST_ID, List.of(LIKE_ID, OTHER_LIKE_ID))));
    }

    @ParameterizedTest(name = "{0} 메시지는 계약 파일과 같은 JSON으로 직렬화된다")
    @MethodSource("messages")
    void serializesToContract(String eventType, Object message) throws Exception {
        // given
        String contract = KafkaContracts.read(TOPIC, eventType);

        // when
        String json = objectMapper.writeValueAsString(message);

        // then
        JSONAssert.assertEquals(contract, json, JSONCompareMode.STRICT);
    }

    @Test
    @DisplayName("이 토픽으로 가는 이벤트 타입마다 계약 파일과 대표 메시지가 있다")
    void everyEventTypeHasContract() {
        // given
        Set<String> eventTypes = Arrays.stream(LikeEventType.values())
                .filter(type -> type.getTopicKey().equals(TOPIC_KEY))
                .map(LikeEventType::getEventType)
                .collect(Collectors.toSet());
        Set<String> sampled = messages().map(args -> (String) args.get()[0]).collect(Collectors.toSet());

        // when
        Set<String> contracts = KafkaContracts.eventTypes(TOPIC);

        // then
        assertThat(contracts).isEqualTo(eventTypes).isEqualTo(sampled);
    }
}
