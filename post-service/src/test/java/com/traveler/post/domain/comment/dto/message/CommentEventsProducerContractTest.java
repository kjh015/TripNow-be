package com.traveler.post.domain.comment.dto.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.post.domain.comment.enums.CommentEventType;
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

/** post-service.comment.events 생산자 계약. Outbox가 쓰는 objectMapper.writeValueAsString(DTO)와 같은 방식으로 직렬화한다. */
@JsonTest
class CommentEventsProducerContractTest {

    private static final String TOPIC = "post-service.comment.events";
    private static final String TOPIC_KEY = "comment-events";

    private static final Long COMMENT_ID = 20L;
    private static final Long OTHER_COMMENT_ID = 21L;
    private static final Long POST_ID = 10L;
    private static final Long MEMBER_ID = 2L;
    private static final Instant CREATED_AT = Instant.parse("2026-10-01T09:00:00.123456Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-10-02T09:00:00.123456Z");

    @Autowired
    private ObjectMapper objectMapper;

    static Stream<Arguments> messages() {
        return Stream.of(
                arguments(
                        "CREATED",
                        new CommentMessage.CreatedDTO(COMMENT_ID, POST_ID, MEMBER_ID, "좋은 정보 감사합니다", 4, CREATED_AT)),
                arguments("UPDATED", new CommentMessage.UpdatedDTO(COMMENT_ID, "다시 가 보고 싶네요", 5, UPDATED_AT)),
                arguments("DELETED", new CommentMessage.DeletedDTO(COMMENT_ID)),
                arguments(
                        "BATCH_DELETED",
                        new CommentMessage.BatchDeletedDTO(POST_ID, List.of(COMMENT_ID, OTHER_COMMENT_ID))));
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
        Set<String> eventTypes = Arrays.stream(CommentEventType.values())
                .filter(type -> type.getTopicKey().equals(TOPIC_KEY))
                .map(CommentEventType::getEventType)
                .collect(Collectors.toSet());
        Set<String> sampled = messages().map(args -> (String) args.get()[0]).collect(Collectors.toSet());

        // when
        Set<String> contracts = KafkaContracts.eventTypes(TOPIC);

        // then
        assertThat(contracts).isEqualTo(eventTypes).isEqualTo(sampled);
    }
}
