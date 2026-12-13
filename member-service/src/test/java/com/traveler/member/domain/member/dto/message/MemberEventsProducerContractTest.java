package com.traveler.member.domain.member.dto.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.member.domain.member.enums.MemberEventType;
import com.traveler.member.domain.member.enums.WithdrawalReason;
import com.traveler.member.testsupport.KafkaContracts;
import java.time.Instant;
import java.util.Arrays;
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

/** member-service.member.events 생산자 계약. Outbox가 쓰는 objectMapper.writeValueAsString(DTO)와 같은 방식으로 직렬화한다. */
@JsonTest
class MemberEventsProducerContractTest {

    private static final String TOPIC = "member-service.member.events";
    private static final String TOPIC_KEY = "member-events";

    private static final Long MEMBER_ID = 1L;
    private static final Instant WITHDRAWN_AT = Instant.parse("2026-10-03T09:00:00.123456Z");

    @Autowired
    private ObjectMapper objectMapper;

    static Stream<Arguments> messages() {
        return Stream.of(
                arguments("WITHDRAWN", new MemberMessage.WithdrawnDTO(MEMBER_ID, WITHDRAWN_AT, WithdrawalReason.USER)));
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
        Set<String> eventTypes = Arrays.stream(MemberEventType.values())
                .filter(type -> type.getTopicKey().equals(TOPIC_KEY))
                .map(MemberEventType::getEventType)
                .collect(Collectors.toSet());
        Set<String> sampled = messages().map(args -> (String) args.get()[0]).collect(Collectors.toSet());

        // when
        Set<String> contracts = KafkaContracts.eventTypes(TOPIC);

        // then
        assertThat(contracts).isEqualTo(eventTypes).isEqualTo(sampled);
    }
}
