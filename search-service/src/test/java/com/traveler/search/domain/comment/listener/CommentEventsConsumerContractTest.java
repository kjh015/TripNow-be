package com.traveler.search.domain.comment.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.search.domain.comment.dto.message.CommentSearchMessage;
import com.traveler.search.domain.comment.service.CommentSearchCommandService;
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

/** post-service.comment.events 소비자 계약. 계약 파일을 payload로 실제 Consumer에 넣고 Service가 받은 DTO를 확인한다. */
@JsonTest
@ExtendWith(MockitoExtension.class)
class CommentEventsConsumerContractTest {

    private static final String TOPIC = "post-service.comment.events";
    private static final String KEY = "10";
    private static final String EVENT_ID = "event-1";

    private static final Long COMMENT_ID = 20L;
    private static final Long OTHER_COMMENT_ID = 21L;
    private static final Long POST_ID = 10L;
    private static final Long MEMBER_ID = 2L;
    private static final Instant CREATED_AT = Instant.parse("2026-10-01T09:00:00.123456Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-10-02T09:00:00.123456Z");

    @Autowired
    private ObjectMapper objectMapper;

    @Mock
    private CommentSearchCommandService commandService;

    @Mock
    private Acknowledgment ack;

    private CommentSearchMessageConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new CommentSearchMessageConsumer(commandService, objectMapper);
    }

    static Stream<String> contractEventTypes() {
        return KafkaContracts.eventTypes(TOPIC).stream().sorted();
    }

    @Test
    @DisplayName("CREATED 계약 파일을 받으면 모든 필드가 채워진 생성 DTO로 문서를 만든다")
    void createdContractIsReadAsCreatedDto() {
        // given
        String payload = KafkaContracts.read(TOPIC, "CREATED");
        CommentSearchMessage.CreatedDTO expected =
                new CommentSearchMessage.CreatedDTO(COMMENT_ID, POST_ID, MEMBER_ID, "좋은 정보 감사합니다", 4, CREATED_AT);

        // when
        consumer.consume(payload, "CREATED", KEY, EVENT_ID, ack);

        // then
        ArgumentCaptor<CommentSearchMessage.CreatedDTO> captor =
                ArgumentCaptor.forClass(CommentSearchMessage.CreatedDTO.class);
        verify(commandService).createDocument(captor.capture());
        assertThat(captor.getValue()).usingRecursiveComparison().isEqualTo(expected);
    }

    @Test
    @DisplayName("UPDATED 계약 파일을 받으면 모든 필드가 채워진 수정 DTO로 문서를 고친다")
    void updatedContractIsReadAsUpdatedDto() {
        // given
        String payload = KafkaContracts.read(TOPIC, "UPDATED");
        CommentSearchMessage.UpdatedDTO expected =
                new CommentSearchMessage.UpdatedDTO(COMMENT_ID, "다시 가 보고 싶네요", 5, UPDATED_AT);

        // when
        consumer.consume(payload, "UPDATED", KEY, EVENT_ID, ack);

        // then
        ArgumentCaptor<CommentSearchMessage.UpdatedDTO> captor =
                ArgumentCaptor.forClass(CommentSearchMessage.UpdatedDTO.class);
        verify(commandService).updateDocument(captor.capture());
        assertThat(captor.getValue()).usingRecursiveComparison().isEqualTo(expected);
    }

    @Test
    @DisplayName("DELETED 계약 파일을 받으면 댓글 ID가 채워진 삭제 DTO로 문서를 지운다")
    void deletedContractIsReadAsDeletedDto() {
        // given
        String payload = KafkaContracts.read(TOPIC, "DELETED");
        CommentSearchMessage.DeletedDTO expected = new CommentSearchMessage.DeletedDTO(COMMENT_ID);

        // when
        consumer.consume(payload, "DELETED", KEY, EVENT_ID, ack);

        // then
        ArgumentCaptor<CommentSearchMessage.DeletedDTO> captor =
                ArgumentCaptor.forClass(CommentSearchMessage.DeletedDTO.class);
        verify(commandService).deleteDocument(captor.capture());
        assertThat(captor.getValue()).usingRecursiveComparison().isEqualTo(expected);
    }

    @Test
    @DisplayName("BATCH_DELETED 계약 파일을 받으면 게시글 ID와 댓글 ID 목록이 채워진 DTO로 문서를 한꺼번에 지운다")
    void batchDeletedContractIsReadAsBatchDeletedDto() {
        // given
        String payload = KafkaContracts.read(TOPIC, "BATCH_DELETED");
        CommentSearchMessage.BatchDeletedDTO expected =
                new CommentSearchMessage.BatchDeletedDTO(POST_ID, List.of(COMMENT_ID, OTHER_COMMENT_ID));

        // when
        consumer.consume(payload, "BATCH_DELETED", KEY, EVENT_ID, ack);

        // then
        ArgumentCaptor<CommentSearchMessage.BatchDeletedDTO> captor =
                ArgumentCaptor.forClass(CommentSearchMessage.BatchDeletedDTO.class);
        verify(commandService).deleteDocuments(captor.capture());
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
