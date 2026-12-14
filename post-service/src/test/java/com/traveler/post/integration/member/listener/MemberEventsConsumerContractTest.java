package com.traveler.post.integration.member.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.post.integration.member.dto.message.MemberMessage;
import com.traveler.post.integration.member.facade.MemberWithdrawalFacade;
import com.traveler.post.testsupport.KafkaContracts;
import java.time.Instant;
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
 * member-service.member.events 소비자 계약. Consumer는 회원 ID만 Facade로 넘기므로, 나머지 필드(탈퇴 시각, 사유)가 소비자 DTO로 읽히는지는 Consumer와
 * 같은 ObjectMapper로 직접 읽어 확인한다.
 */
@JsonTest
@ExtendWith(MockitoExtension.class)
class MemberEventsConsumerContractTest {

    private static final String TOPIC = "member-service.member.events";
    private static final String KEY = "1";
    private static final String EVENT_ID = "event-1";

    private static final Long MEMBER_ID = 1L;
    private static final Instant WITHDRAWN_AT = Instant.parse("2026-10-03T09:00:00.123456Z");

    @Autowired
    private ObjectMapper objectMapper;

    @Mock
    private MemberWithdrawalFacade memberWithdrawalFacade;

    @Mock
    private Acknowledgment ack;

    private MemberEventConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new MemberEventConsumer(memberWithdrawalFacade, objectMapper);
    }

    static Stream<String> contractEventTypes() {
        return KafkaContracts.eventTypes(TOPIC).stream().sorted();
    }

    @Test
    @DisplayName("WITHDRAWN 계약 파일은 모든 필드가 채워진 탈퇴 DTO로 읽힌다")
    void withdrawnContractIsReadAsWithdrawnDto() throws Exception {
        // given
        String payload = KafkaContracts.read(TOPIC, "WITHDRAWN");
        MemberMessage.WithdrawnDTO expected = new MemberMessage.WithdrawnDTO(MEMBER_ID, WITHDRAWN_AT, "USER");

        // when
        MemberMessage.WithdrawnDTO dto = objectMapper.readValue(payload, MemberMessage.WithdrawnDTO.class);

        // then
        assertThat(dto).usingRecursiveComparison().isEqualTo(expected);
    }

    @Test
    @DisplayName("WITHDRAWN 계약 파일을 받으면 그 회원의 콘텐츠 정리를 시작한다")
    void withdrawnContractDeletesMemberContent() {
        // given
        String payload = KafkaContracts.read(TOPIC, "WITHDRAWN");

        // when
        consumer.consume(payload, "WITHDRAWN", KEY, EVENT_ID, ack);

        // then
        verify(memberWithdrawalFacade).deleteContent(MEMBER_ID);
    }

    @ParameterizedTest(name = "{0} 계약 파일은 지원하는 이벤트 타입으로 처리된다")
    @MethodSource("contractEventTypes")
    void everyContractIsSupported(String eventType) {
        // given
        String payload = KafkaContracts.read(TOPIC, eventType);

        // when
        consumer.consume(payload, eventType, KEY, EVENT_ID, ack);

        // then
        assertThat(mockingDetails(memberWithdrawalFacade).getInvocations()).hasSize(1);
        verify(ack).acknowledge();
    }
}
