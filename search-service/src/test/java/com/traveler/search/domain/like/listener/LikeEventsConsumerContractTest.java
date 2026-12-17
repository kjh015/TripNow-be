package com.traveler.search.domain.like.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.search.domain.like.dto.message.LikeSearchMessage;
import com.traveler.search.domain.like.service.LikeSearchCommandService;
import com.traveler.search.testsupport.KafkaContracts;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.kafka.support.Acknowledgment;

/** post-service.like.events 소비자 계약. 계약 파일을 payload로 실제 Consumer에 넣고 Service가 받은 DTO를 확인한다. */
@JsonTest
@ExtendWith(MockitoExtension.class)
class LikeEventsConsumerContractTest {

    private static final String TOPIC = "post-service.like.events";
    private static final String KEY = "10";
    private static final String EVENT_ID = "event-1";

    private static final Long LIKE_ID = 30L;
    private static final Long OTHER_LIKE_ID = 31L;
    private static final Long POST_ID = 10L;
    private static final Long MEMBER_ID = 2L;
    private static final Instant CREATED_AT = Instant.parse("2026-10-01T09:00:00.123456Z");

    @Autowired
    private ObjectMapper objectMapper;

    @Mock
    private LikeSearchCommandService commandService;

    @Mock
    private Acknowledgment ack;

    private LikeSearchMessageConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new LikeSearchMessageConsumer(commandService, objectMapper);
    }

    static Stream<String> contractEventTypes() {
        return KafkaContracts.eventTypes(TOPIC).stream().sorted();
    }

    @Test
    @DisplayName("ADDED 계약 파일을 받으면 모든 필드가 채워진 추가 DTO로 문서를 만든다")
    void addedContractIsReadAsAddedDto() {
        // given
        String payload = KafkaContracts.read(TOPIC, "ADDED");
        LikeSearchMessage.AddedDTO expected = new LikeSearchMessage.AddedDTO(LIKE_ID, POST_ID, MEMBER_ID, CREATED_AT);

        // when
        consumer.consume(payload, "ADDED", KEY, EVENT_ID, ack);

        // then
        ArgumentCaptor<LikeSearchMessage.AddedDTO> captor = ArgumentCaptor.forClass(LikeSearchMessage.AddedDTO.class);
        verify(commandService).addDocument(captor.capture());
        assertThat(captor.getValue()).usingRecursiveComparison().isEqualTo(expected);
    }

    @Test
    @DisplayName("REMOVED 계약 파일을 받으면 좋아요 ID가 채워진 취소 DTO로 문서를 지운다")
    void removedContractIsReadAsRemovedDto() {
        // given
        String payload = KafkaContracts.read(TOPIC, "REMOVED");
        LikeSearchMessage.RemovedDTO expected = new LikeSearchMessage.RemovedDTO(LIKE_ID);

        // when
        consumer.consume(payload, "REMOVED", KEY, EVENT_ID, ack);

        // then
        ArgumentCaptor<LikeSearchMessage.RemovedDTO> captor =
                ArgumentCaptor.forClass(LikeSearchMessage.RemovedDTO.class);
        verify(commandService).removeDocument(captor.capture());
        assertThat(captor.getValue()).usingRecursiveComparison().isEqualTo(expected);
    }

    @Test
    @DisplayName("BATCH_REMOVED 계약 파일을 받으면 게시글 ID와 좋아요 ID 목록이 채워진 DTO로 문서를 한꺼번에 지운다")
    void batchRemovedContractIsReadAsBatchRemovedDto() {
        // given
        String payload = KafkaContracts.read(TOPIC, "BATCH_REMOVED");
        LikeSearchMessage.BatchRemovedDTO expected =
                new LikeSearchMessage.BatchRemovedDTO(POST_ID, List.of(LIKE_ID, OTHER_LIKE_ID));

        // when
        consumer.consume(payload, "BATCH_REMOVED", KEY, EVENT_ID, ack);

        // then
        ArgumentCaptor<LikeSearchMessage.BatchRemovedDTO> captor =
                ArgumentCaptor.forClass(LikeSearchMessage.BatchRemovedDTO.class);
        verify(commandService).removeDocuments(captor.capture());
        assertThat(captor.getValue()).usingRecursiveComparison().isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} 계약 파일은 지원하는 이벤트 타입으로 처리된다")
    @MethodSource("contractEventTypes")
    void everyContractIsSupported(String eventType) {
        // given
        String payload = KafkaContracts.read(TOPIC, eventType);

        // when
        consumer.consume(payload, eventType, KEY, EVENT_ID, ack);

        // then
        assertThat(mockingDetails(commandService).getInvocations()).hasSize(1);
        verify(ack).acknowledge();
    }
}
