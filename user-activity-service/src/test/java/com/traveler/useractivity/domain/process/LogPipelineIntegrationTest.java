package com.traveler.useractivity.domain.process;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.useractivity.domain.process.core.code.ProcessFailCode;
import com.traveler.useractivity.domain.process.format.message.RawLog;
import com.traveler.useractivity.domain.rule.dedup.definition.DedupSpec;
import com.traveler.useractivity.domain.rule.dedup.entity.DedupRule;
import com.traveler.useractivity.domain.rule.dedup.enums.MatchType;
import com.traveler.useractivity.domain.rule.dedup.repository.DedupRuleRepository;
import com.traveler.useractivity.domain.rule.filter.entity.FilterRule;
import com.traveler.useractivity.domain.rule.filter.repository.FilterRuleRepository;
import com.traveler.useractivity.domain.rule.format.entity.FormatRule;
import com.traveler.useractivity.domain.rule.format.repository.FormatRuleRepository;
import com.traveler.useractivity.domain.rule.process.entity.LogProcess;
import com.traveler.useractivity.domain.rule.process.repository.LogProcessRepository;
import com.traveler.useractivity.global.kafka.KafkaTopicProperties;
import com.traveler.useractivity.testsupport.IntegrationTestSupport;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.skyscreamer.jsonassert.JSONAssert;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;

/**
 * 원본 로그가 Format → Filter → Dedup → Sink 토픽을 거쳐 user-activity-service.sink.events까지 흘러가는지 확인한다.
 *
 * <p>규칙은 DB에서 읽어 로그 프로세스 ID별로 캐시된다. 테스트마다 이름이 겹치지 않는 로그 프로세스를 새로 만들어
 * 캐시에 남은 다른 테스트의 규칙을 읽지 않게 한다. 실패한 로그는 실패 정보(failInfo)를 달고 sink 스트림으로 가며,
 * Sink는 이를 이벤트로 내보내지 않는다(이력 색인은 sink 스트림을 읽는 Logstash가 맡는다). 그래서 실패 기록은
 * sink 스트림의 실패 메시지로 확인한다.
 */
class LogPipelineIntegrationTest extends IntegrationTestSupport {

    // 리스너 네 단계를 차례로 거치고, 처음 실행되는 테스트는 리스너의 파티션 할당까지 기다린다
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String LOG_PROCESS_HEADER = "X-Log-Process-Code";
    private static final String VIEW_EVENT = "travel_detail_pageview";
    private static final String EVENT_TYPE = "POST_VIEWED";

    private static final Long VIEWED_POST_ID = 1001L;
    private static final Long FILTERED_POST_ID = 2001L;
    private static final Long FILTER_PASSED_POST_ID = 2002L;
    private static final Long DUPLICATED_POST_ID = 3001L;
    private static final Long DEDUP_PASSED_POST_ID = 3002L;
    private static final String USER_ID = "user-1";

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private KafkaTopicProperties topics;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private LogProcessRepository logProcessRepository;

    @Autowired
    private FormatRuleRepository formatRuleRepository;

    @Autowired
    private FilterRuleRepository filterRuleRepository;

    @Autowired
    private DedupRuleRepository dedupRuleRepository;

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    private Consumer<String, String> consumer;
    private final List<ConsumerRecord<String, String>> received = new ArrayList<>();

    @BeforeEach
    void setUp() {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                bootstrapServers,
                ConsumerConfig.GROUP_ID_CONFIG,
                "log-pipeline-it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,
                "earliest");
        consumer = new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(), new StringDeserializer())
                .createConsumer();
        consumer.subscribe(List.of(topics.sinkEvents(), topics.sinkStream()));
    }

    @AfterEach
    void tearDown() {
        consumer.close();
    }

    @Test
    @DisplayName("게시글 상세 조회 로그를 넣으면 sink.events에 같은 로그의 traceId로 만든 POST_VIEWED 메시지가 나온다")
    void viewLogFlowsToSinkEventsAsPostViewed() throws Exception {
        // given
        LogProcess logProcess = saveProcessWithFormatRule();

        // when
        sendRawLog(logProcess, viewPath(VIEWED_POST_ID));

        // then
        ConsumerRecord<String, String> event = awaitRecord(postViewed(VIEWED_POST_ID));
        ConsumerRecord<String, String> sunk = awaitRecord(sinkSucceeded(VIEWED_POST_ID));
        JSONAssert.assertEquals("{\"postId\":" + VIEWED_POST_ID + "}", event.value(), JSONCompareMode.STRICT);
        assertThat(header(event, "event-type")).isEqualTo(EVENT_TYPE);
        String traceId = json(sunk).at("/metadata/traceId").asText();
        assertThat(header(event, "event-id")).isEqualTo(EVENT_TYPE + ":" + traceId);
    }

    @Test
    @DisplayName("필터 규칙에 걸린 로그는 sink.events에 나오지 않고 FILTER_CONDITION_MISMATCH 실패로 sink 스트림에 남는다")
    void filteredLogIsRecordedAsFailureAndNotPublished() throws Exception {
        // given
        LogProcess logProcess = saveProcessWithFormatRule();
        FilterRule filterRule = filterRuleRepository.save(FilterRule.builder()
                .logProcess(logProcess)
                .name("bot-block")
                .expression("#bot != true")
                .conditions(List.of())
                .isActive(true)
                .build());

        // when
        sendRawLog(logProcess, viewPath(FILTERED_POST_ID) + "&bot=true");
        sendRawLog(logProcess, viewPath(FILTER_PASSED_POST_ID));

        // then
        JsonNode failure = json(awaitRecord(sinkFailed(ProcessFailCode.FILTER_CONDITION_MISMATCH, FILTERED_POST_ID)));
        awaitRecord(postViewed(FILTER_PASSED_POST_ID));
        assertThat(failure.at("/failInfo/stage").asText()).isEqualTo("FILTER");
        assertThat(failure.at("/failInfo/failRuleId").asLong()).isEqualTo(filterRule.getId());
        assertThat(received).noneMatch(postViewed(FILTERED_POST_ID));
    }

    @Test
    @DisplayName("같은 중복 키의 로그를 두 번 넣으면 sink.events에는 한 번만 나오고 두 번째는 DEDUP_DUPLICATED_LOG 실패로 남는다")
    void duplicatedLogIsPublishedOnce() throws Exception {
        // given
        LogProcess logProcess = saveProcessWithFormatRule();
        DedupRule dedupRule = dedupRuleRepository.save(DedupRule.builder()
                .logProcess(logProcess)
                .name("view-once")
                .rules(List.of(new DedupSpec(
                        List.of(
                                new DedupSpec.Condition("userId", null, MatchType.ANY_VALUE),
                                new DedupSpec.Condition("postId", null, MatchType.ANY_VALUE)),
                        new DedupSpec.ExpirationTime(0, 1, 0, 0))))
                .isActive(true)
                .build());
        String duplicatedPath = viewPath(DUPLICATED_POST_ID) + "&userId=" + USER_ID;

        // when
        sendRawLog(logProcess, duplicatedPath);
        sendRawLog(logProcess, duplicatedPath);
        sendRawLog(logProcess, viewPath(DEDUP_PASSED_POST_ID) + "&userId=" + USER_ID);

        // then
        JsonNode failure = json(awaitRecord(sinkFailed(ProcessFailCode.DEDUP_DUPLICATED_LOG, DUPLICATED_POST_ID)));
        awaitRecord(postViewed(DUPLICATED_POST_ID));
        awaitRecord(postViewed(DEDUP_PASSED_POST_ID));
        assertThat(failure.at("/failInfo/failRuleId").asLong()).isEqualTo(dedupRule.getId());
        assertThat(received).filteredOn(postViewed(DUPLICATED_POST_ID)).hasSize(1);
    }

    private LogProcess saveProcessWithFormatRule() {
        LogProcess logProcess = logProcessRepository.save(
                LogProcess.builder().name("pipeline-it-" + UUID.randomUUID()).build());
        formatRuleRepository.save(FormatRule.builder()
                .logProcess(logProcess)
                .name("query-params")
                .fieldMappings(objectMapper.valueToTree(
                        Map.of("event", "event", "postId", "postId", "userId", "userId", "bot", "bot")))
                .isActive(true)
                .build());
        return logProcess;
    }

    private static String viewPath(Long postId) {
        return "/log?event=" + VIEW_EVENT + "&postId=" + postId;
    }

    private void sendRawLog(LogProcess logProcess, String path) throws Exception {
        RawLog rawLog = new RawLog("127.0.0.1", "-", "-", "GET", path, "200", "0", "-", "test-agent");
        ProducerRecord<String, String> record =
                new ProducerRecord<>(topics.formatStream(), objectMapper.writeValueAsString(rawLog));
        record.headers().add(LOG_PROCESS_HEADER, logProcess.getName().getBytes(StandardCharsets.UTF_8));
        kafkaTemplate.send(record).get();
    }

    private ConsumerRecord<String, String> awaitRecord(Predicate<ConsumerRecord<String, String>> matcher) {
        return await().atMost(TIMEOUT)
                .until(
                        () -> {
                            consumer.poll(Duration.ofMillis(200)).forEach(received::add);
                            return received.stream().filter(matcher).findFirst().orElse(null);
                        },
                        Objects::nonNull);
    }

    private Predicate<ConsumerRecord<String, String>> postViewed(Long postId) {
        return record -> topics.sinkEvents().equals(record.topic())
                && json(record).path("postId").asLong() == postId;
    }

    private Predicate<ConsumerRecord<String, String>> sinkSucceeded(Long postId) {
        return record ->
                isSinkStreamOf(record, postId) && json(record).path("success").asBoolean();
    }

    private Predicate<ConsumerRecord<String, String>> sinkFailed(ProcessFailCode code, Long postId) {
        return record -> isSinkStreamOf(record, postId)
                && code.name().equals(json(record).at("/failInfo/code").asText());
    }

    private boolean isSinkStreamOf(ConsumerRecord<String, String> record, Long postId) {
        return topics.sinkStream().equals(record.topic())
                && String.valueOf(postId).equals(json(record).at("/data/postId").asText());
    }

    private JsonNode json(ConsumerRecord<String, String> record) {
        try {
            return objectMapper.readTree(record.value());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("JSON이 아닌 메시지: " + record.value(), e);
        }
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        Header header = record.headers().lastHeader(name);
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }
}
