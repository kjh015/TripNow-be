package com.traveler.useractivity.domain.process.sink.handler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.useractivity.domain.process.core.message.LogMetadata;
import com.traveler.useractivity.domain.process.core.message.LogPayload;
import com.traveler.useractivity.global.kafka.KafkaProducer;
import com.traveler.useractivity.global.kafka.KafkaTopicProperties;
import com.traveler.useractivity.testsupport.KafkaContracts;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;

/**
 * user-activity-service.sink.events 생산자 계약. 이 토픽으로 보내는 곳은 PostViewedSinkHandler 하나이고 이벤트 타입은 핸들러의 상수라, 핸들러를
 * 실행해 Kafka로 넘기는 payload와 event-type을 잡아 계약 파일과 비교한다. 이 토픽으로 보내는 핸들러가 늘면 여기에 함께 더한다.
 */
@JsonTest
@ExtendWith(MockitoExtension.class)
class SinkEventsProducerContractTest {

    private static final String TOPIC = "user-activity-service.sink.events";
    private static final String TRACE_ID = "trace-1";

    @Autowired
    private ObjectMapper objectMapper;

    @Mock
    private KafkaProducer kafkaProducer;

    private PostViewedSinkHandler handler;

    @BeforeEach
    void setUp() {
        KafkaTopicProperties topics =
                new KafkaTopicProperties("format-stream", "filter-stream", "dedup-stream", "sink-stream", TOPIC);
        handler = new PostViewedSinkHandler(kafkaProducer, topics, objectMapper);
    }

    @Test
    @DisplayName("게시글 조회 로그를 처리하면 POST_VIEWED 계약 파일과 같은 payload를 보낸다")
    void postViewedSerializesToContract() throws Exception {
        // given
        given(kafkaProducer.send(eq(TOPIC), anyString(), anyString(), anyString()))
                .willReturn(CompletableFuture.completedFuture(null));
        LogPayload<Map<String, String>> log = LogPayload.success(
                new LogMetadata(TRACE_ID, 1L, "sink"), Map.of("event", "travel_detail_pageview", "postId", "10"));

        // when
        handler.handle(log).join();

        // then
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> eventType = ArgumentCaptor.forClass(String.class);
        verify(kafkaProducer).send(eq(TOPIC), payload.capture(), eventType.capture(), eq("POST_VIEWED:" + TRACE_ID));
        assertThat(KafkaContracts.eventTypes(TOPIC)).containsExactly(eventType.getValue());
        JSONAssert.assertEquals(
                KafkaContracts.read(TOPIC, eventType.getValue()), payload.getValue(), JSONCompareMode.STRICT);
    }
}
