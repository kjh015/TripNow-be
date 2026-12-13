package com.traveler.member.integration.post.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.member.domain.member.service.command.MemberWithdrawalCommandService;
import com.traveler.member.integration.post.dto.message.PostMessage;
import com.traveler.member.testsupport.KafkaContracts;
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
 * post-service.content.events 소비자 계약. Consumer는 회원 ID와 정리 시각만 Service로 넘기므로, 나머지 필드(정리한 글·댓글·좋아요 수)가 소비자 DTO로
 * 읽히는지는 Consumer와 같은 ObjectMapper로 직접 읽어 확인한다.
 */
@JsonTest
@ExtendWith(MockitoExtension.class)
class ContentEventsConsumerContractTest {

    private static final String TOPIC = "post-service.content.events";
    private static final String KEY = "1";
    private static final String EVENT_ID = "event-1";

    private static final Long MEMBER_ID = 1L;
    private static final Instant DELETED_AT = Instant.parse("2026-10-03T09:00:00.123456Z");

    @Autowired
    private ObjectMapper objectMapper;

    @Mock
    private MemberWithdrawalCommandService memberWithdrawalCommandService;

    @Mock
    private Acknowledgment ack;

    private PostEventConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new PostEventConsumer(memberWithdrawalCommandService, objectMapper);
    }

    static Stream<String> contractEventTypes() {
        return KafkaContracts.eventTypes(TOPIC).stream().sorted();
    }

    @Test
    @DisplayName("CONTENT_DELETED 계약 파일은 모든 필드가 채워진 정리 완료 DTO로 읽힌다")
    void contentDeletedContractIsReadAsContentDeletedDto() throws Exception {
        // given
        String payload = KafkaContracts.read(TOPIC, "CONTENT_DELETED");
        PostMessage.ContentDeletedDTO expected = new PostMessage.ContentDeletedDTO(MEMBER_ID, DELETED_AT, 3, 4, 5);

        // when
        PostMessage.ContentDeletedDTO dto = objectMapper.readValue(payload, PostMessage.ContentDeletedDTO.class);

        // then
        assertThat(dto).usingRecursiveComparison().isEqualTo(expected);
    }

    @Test
    @DisplayName("CONTENT_DELETED 계약 파일을 받으면 그 회원의 콘텐츠 정리 완료를 정리 시각과 함께 기록한다")
    void contentDeletedContractMarksContentDeleted() {
        // given
        String payload = KafkaContracts.read(TOPIC, "CONTENT_DELETED");

        // when
        consumer.consume(payload, "CONTENT_DELETED", KEY, EVENT_ID, ack);

        // then
        verify(memberWithdrawalCommandService).markContentDeleted(MEMBER_ID, DELETED_AT);
    }

    @ParameterizedTest(name = "{0} 계약 파일은 지원하는 이벤트 타입으로 처리된다")
    @MethodSource("contractEventTypes")
    void everyContractIsSupported(String eventType) {
        // given
        String payload = KafkaContracts.read(TOPIC, eventType);

        // when
        consumer.consume(payload, eventType, KEY, EVENT_ID, ack);

        // then
        assertThat(mockingDetails(memberWithdrawalCommandService).getInvocations())
                .hasSize(1);
        verify(ack).acknowledge();
    }
}
