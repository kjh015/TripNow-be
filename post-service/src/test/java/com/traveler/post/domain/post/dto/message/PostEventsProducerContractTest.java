package com.traveler.post.domain.post.dto.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.post.domain.post.enums.Category;
import com.traveler.post.domain.post.enums.PostEventType;
import com.traveler.post.domain.post.enums.Region;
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

/** post-service.post.events 생산자 계약. Outbox가 쓰는 objectMapper.writeValueAsString(DTO)와 같은 방식으로 직렬화한다. */
@JsonTest
class PostEventsProducerContractTest {

    private static final String TOPIC = "post-service.post.events";
    private static final String TOPIC_KEY = "post-events";

    private static final Long POST_ID = 10L;
    private static final Long MEMBER_ID = 1L;
    private static final Long VERSION = 3L;
    private static final Instant CREATED_AT = Instant.parse("2026-10-01T09:00:00.123456Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-10-02T09:00:00.123456Z");
    private static final Instant DELETED_AT = Instant.parse("2026-10-03T09:00:00.123456Z");
    private static final List<PostMessage.ImageInfo> IMAGES =
            List.of(new PostMessage.ImageInfo("posts/10/a.png", 0), new PostMessage.ImageInfo("posts/10/b.png", 1));

    @Autowired
    private ObjectMapper objectMapper;

    static Stream<Arguments> messages() {
        return Stream.of(
                arguments(
                        "CREATED",
                        new PostMessage.CreatedDTO(
                                POST_ID,
                                MEMBER_ID,
                                "부산 여행",
                                "해운대 산책 후기",
                                Category.NATURE,
                                Region.BUSAN,
                                "해운대",
                                "부산광역시 해운대구",
                                CREATED_AT,
                                IMAGES,
                                VERSION)),
                arguments(
                        "UPDATED",
                        new PostMessage.UpdatedDTO(
                                POST_ID,
                                MEMBER_ID,
                                "부산 여행",
                                "해운대 산책 후기",
                                Category.NATURE,
                                Region.BUSAN,
                                "해운대",
                                "부산광역시 해운대구",
                                CREATED_AT,
                                UPDATED_AT,
                                IMAGES,
                                VERSION)),
                arguments("DELETED", new PostMessage.DeletedDTO(POST_ID, VERSION, DELETED_AT)),
                arguments("STAT_UPDATED", new PostMessage.UpdateStatDTO(POST_ID, 4.5, 2L, 5L, 100L, 1790000000000L)));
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
        Set<String> eventTypes = Arrays.stream(PostEventType.values())
                .filter(type -> type.getTopicKey().equals(TOPIC_KEY))
                .map(PostEventType::getEventType)
                .collect(Collectors.toSet());
        Set<String> sampled = messages().map(args -> (String) args.get()[0]).collect(Collectors.toSet());

        // when
        Set<String> contracts = KafkaContracts.eventTypes(TOPIC);

        // then
        assertThat(contracts).isEqualTo(eventTypes).isEqualTo(sampled);
    }
}
