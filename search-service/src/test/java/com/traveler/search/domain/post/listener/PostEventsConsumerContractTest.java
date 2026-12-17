package com.traveler.search.domain.post.listener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.search.domain.post.dto.message.PostSearchMessage;
import com.traveler.search.domain.post.service.PostSearchCommandService;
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

/** post-service.post.events 소비자 계약. 계약 파일을 payload로 실제 Consumer에 넣고 Service가 받은 DTO를 확인한다. */
@JsonTest
@ExtendWith(MockitoExtension.class)
class PostEventsConsumerContractTest {

    private static final String TOPIC = "post-service.post.events";
    private static final String KEY = "10";
    private static final String EVENT_ID = "event-1";

    private static final Long POST_ID = 10L;
    private static final Long MEMBER_ID = 1L;
    private static final Long VERSION = 3L;
    private static final Instant CREATED_AT = Instant.parse("2026-10-01T09:00:00.123456Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-10-02T09:00:00.123456Z");
    private static final Instant DELETED_AT = Instant.parse("2026-10-03T09:00:00.123456Z");
    private static final List<PostSearchMessage.ImageInfo> IMAGES = List.of(
            new PostSearchMessage.ImageInfo("posts/10/a.png", 0), new PostSearchMessage.ImageInfo("posts/10/b.png", 1));

    @Autowired
    private ObjectMapper objectMapper;

    @Mock
    private PostSearchCommandService commandService;

    @Mock
    private Acknowledgment ack;

    private PostSearchMessageConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new PostSearchMessageConsumer(commandService, objectMapper);
    }

    static Stream<String> contractEventTypes() {
        return KafkaContracts.eventTypes(TOPIC).stream().sorted();
    }

    @Test
    @DisplayName("CREATED 계약 파일을 받으면 모든 필드가 채워진 생성 DTO로 문서를 만든다")
    void createdContractIsReadAsCreatedDto() {
        // given
        String payload = KafkaContracts.read(TOPIC, "CREATED");
        PostSearchMessage.CreatedDTO expected = new PostSearchMessage.CreatedDTO(
                POST_ID,
                MEMBER_ID,
                "부산 여행",
                "해운대 산책 후기",
                "NATURE",
                "BUSAN",
                "해운대",
                "부산광역시 해운대구",
                CREATED_AT,
                IMAGES,
                VERSION);

        // when
        consumer.consume(payload, "CREATED", KEY, EVENT_ID, ack);

        // then
        ArgumentCaptor<PostSearchMessage.CreatedDTO> captor =
                ArgumentCaptor.forClass(PostSearchMessage.CreatedDTO.class);
        verify(commandService).createDocument(captor.capture());
        assertThat(captor.getValue()).usingRecursiveComparison().isEqualTo(expected);
    }

    @Test
    @DisplayName("UPDATED 계약 파일을 받으면 모든 필드가 채워진 수정 DTO로 문서를 고친다")
    void updatedContractIsReadAsUpdatedDto() {
        // given
        String payload = KafkaContracts.read(TOPIC, "UPDATED");
        PostSearchMessage.UpdatedDTO expected = new PostSearchMessage.UpdatedDTO(
                POST_ID,
                MEMBER_ID,
                "부산 여행",
                "해운대 산책 후기",
                "NATURE",
                "BUSAN",
                "해운대",
                "부산광역시 해운대구",
                CREATED_AT,
                UPDATED_AT,
                IMAGES,
                VERSION);

        // when
        consumer.consume(payload, "UPDATED", KEY, EVENT_ID, ack);

        // then
        ArgumentCaptor<PostSearchMessage.UpdatedDTO> captor =
                ArgumentCaptor.forClass(PostSearchMessage.UpdatedDTO.class);
        verify(commandService).updateDocument(captor.capture());
        assertThat(captor.getValue()).usingRecursiveComparison().isEqualTo(expected);
    }

    @Test
    @DisplayName("DELETED 계약 파일을 받으면 버전과 삭제 시각이 채워진 삭제 DTO로 문서를 지운다")
    void deletedContractIsReadAsDeletedDto() {
        // given
        String payload = KafkaContracts.read(TOPIC, "DELETED");
        PostSearchMessage.DeletedDTO expected = new PostSearchMessage.DeletedDTO(POST_ID, VERSION, DELETED_AT);

        // when
        consumer.consume(payload, "DELETED", KEY, EVENT_ID, ack);

        // then
        ArgumentCaptor<PostSearchMessage.DeletedDTO> captor =
                ArgumentCaptor.forClass(PostSearchMessage.DeletedDTO.class);
        verify(commandService).deleteDocument(captor.capture());
        assertThat(captor.getValue()).usingRecursiveComparison().isEqualTo(expected);
    }

    @Test
    @DisplayName("STAT_UPDATED 계약 파일을 받으면 생산자 UpdateStatDTO의 필드가 모두 통계 DTO로 읽힌다")
    void statUpdatedContractIsReadAsStatUpdatedDto() {
        // given
        String payload = KafkaContracts.read(TOPIC, "STAT_UPDATED");
        PostSearchMessage.StatUpdatedDTO expected =
                new PostSearchMessage.StatUpdatedDTO(POST_ID, 4.5, 2L, 5L, 100L, 1790000000000L);

        // when
        consumer.consume(payload, "STAT_UPDATED", KEY, EVENT_ID, ack);

        // then
        ArgumentCaptor<PostSearchMessage.StatUpdatedDTO> captor =
                ArgumentCaptor.forClass(PostSearchMessage.StatUpdatedDTO.class);
        verify(commandService).updateStatistics(captor.capture());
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
