package com.traveler.web.domain.search.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.traveler.web.domain.search.dto.response.RankingResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.connection.DefaultMessage;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.TestSseEmitterHandler;

/** 연결 수 지표 노출은 {@code RankingSseMetricsTest}가 맡는다. */
@ExtendWith(MockitoExtension.class)
class RankingServiceTest {

    private static final String RANKING_CHANNEL = "ranking:live";
    private static final String RANKING_CACHE_KEY = "ranking:latest";
    private static final String CONNECTED_HEAD = "event:connected";
    private static final String RANKING_HEAD = "event:ranking-update";
    private static final String HEARTBEAT_HEAD = ":heartbeat";

    private static final RankingResponse.LiveDTO RANKING = new RankingResponse.LiveDTO(
            List.of(new RankingResponse.PostRank(1L, 2L, "제주 한 달 살기", "thumb.png", 9.5)),
            List.of(new RankingResponse.CategoryRank("FOOD", 3.0)),
            List.of(new RankingResponse.RegionRank("JEJU", 4.0)));

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private RedisTemplate<String, Object> redisTemplate;

    @Mock
    private ValueOperations<String, Object> valueOperations;

    @Mock
    private RedisMessageListenerContainer container;

    private RankingService rankingService;

    @BeforeEach
    void setUp() {
        // 비동기 전송을 호출 스레드에서 바로 실행해 전송 결과를 곧바로 확인한다
        rankingService = new RankingService(redisTemplate, container, Runnable::run, objectMapper);
        given(redisTemplate.opsForValue()).willReturn(valueOperations);
    }

    @Nested
    @DisplayName("구독")
    class Subscribe {

        @Test
        @DisplayName("구독하면 연결 수가 늘고, 최신 랭킹이 있으면 연결 이벤트 뒤에 랭킹을 바로 보낸다")
        void subscribeRegistersAndSendsLatestRanking() throws IOException {
            // given
            given(valueOperations.get(RANKING_CACHE_KEY)).willReturn(cachedRanking());

            // when
            SseEmitter emitter = rankingService.subscribe();

            // then
            TestSseEmitterHandler client = TestSseEmitterHandler.attach(emitter);
            assertThat(rankingService.getActiveEmitterCount()).isEqualTo(1);
            assertThat(client.eventHeads()).containsExactly(CONNECTED_HEAD, RANKING_HEAD);
            assertThat(client.lastDataOf("ranking-update")).isEqualTo(RANKING);
        }

        @Test
        @DisplayName("최신 랭킹이 없으면 연결 이벤트만 보낸다")
        void subscribeSendsOnlyConnectedWhenNoLatestRanking() throws IOException {
            // given
            given(valueOperations.get(RANKING_CACHE_KEY)).willReturn(null);

            // when
            SseEmitter emitter = rankingService.subscribe();

            // then
            TestSseEmitterHandler client = TestSseEmitterHandler.attach(emitter);
            assertThat(rankingService.getActiveEmitterCount()).isEqualTo(1);
            assertThat(client.eventHeads()).containsExactly(CONNECTED_HEAD);
        }
    }

    @Nested
    @DisplayName("연결 종료")
    class Disconnect {

        @Test
        @DisplayName("emitter가 완료되면 목록에서 빠진다")
        void removesEmitterOnCompletion() throws IOException {
            // given
            TestSseEmitterHandler client = subscribeClient();

            // when
            client.fireCompletion();

            // then
            assertThat(rankingService.getActiveEmitterCount()).isZero();
        }

        @Test
        @DisplayName("emitter가 타임아웃되면 목록에서 빠진다")
        void removesEmitterOnTimeout() throws IOException {
            // given
            TestSseEmitterHandler client = subscribeClient();

            // when
            client.fireTimeout();

            // then
            assertThat(rankingService.getActiveEmitterCount()).isZero();
        }

        @Test
        @DisplayName("emitter에 오류가 나면 목록에서 빠진다")
        void removesEmitterOnError() throws IOException {
            // given
            TestSseEmitterHandler client = subscribeClient();

            // when
            client.fireError(new IOException("broken pipe"));

            // then
            assertThat(rankingService.getActiveEmitterCount()).isZero();
        }
    }

    @Nested
    @DisplayName("랭킹 브로드캐스트")
    class Broadcast {

        @Test
        @DisplayName("Redis 채널에 랭킹이 오면 등록된 모든 emitter에 보낸다")
        void broadcastsToAllEmitters() throws IOException {
            // given
            MessageListener listener = subscribeRankingChannel();
            TestSseEmitterHandler first = subscribeClient();
            TestSseEmitterHandler second = subscribeClient();

            // when
            listener.onMessage(rankingMessage(objectMapper.writeValueAsBytes(RANKING)), null);

            // then
            assertThat(first.eventHeads()).containsExactly(CONNECTED_HEAD, RANKING_HEAD);
            assertThat(second.eventHeads()).containsExactly(CONNECTED_HEAD, RANKING_HEAD);
            assertThat(first.lastDataOf("ranking-update")).isEqualTo(RANKING);
        }

        @Test
        @DisplayName("연결이 끊겨 전송에 실패한 emitter는 목록에서 빠지고 다른 emitter에는 계속 보낸다")
        void removesDisconnectedEmitterAndKeepsSendingToOthers() throws IOException {
            // given
            MessageListener listener = subscribeRankingChannel();
            TestSseEmitterHandler disconnected = subscribeClient();
            TestSseEmitterHandler alive = subscribeClient();
            disconnected.failSends();

            // when
            listener.onMessage(rankingMessage(objectMapper.writeValueAsBytes(RANKING)), null);

            // then
            assertThat(rankingService.getActiveEmitterCount()).isEqualTo(1);
            assertThat(alive.eventHeads()).containsExactly(CONNECTED_HEAD, RANKING_HEAD);
        }

        @Test
        @DisplayName("이미 완료된 emitter에 보내다 IllegalStateException이 나면 목록에서 빠진다")
        void removesCompletedEmitterOnIllegalState() throws IOException {
            // given
            MessageListener listener = subscribeRankingChannel();
            SseEmitter emitter = rankingService.subscribe();
            TestSseEmitterHandler.attach(emitter);
            // 테스트 Handler는 완료 콜백을 부르지 않아 목록에 남은 채 완료 상태가 된다
            emitter.complete();

            // when
            listener.onMessage(rankingMessage(objectMapper.writeValueAsBytes(RANKING)), null);

            // then
            assertThat(rankingService.getActiveEmitterCount()).isZero();
        }

        @Test
        @DisplayName("랭킹 메시지를 역직렬화할 수 없으면 보내지 않고 emitter도 그대로 둔다")
        void ignoresUnreadableMessage() throws IOException {
            // given
            MessageListener listener = subscribeRankingChannel();
            TestSseEmitterHandler client = subscribeClient();

            // when
            listener.onMessage(rankingMessage("not-json".getBytes(StandardCharsets.UTF_8)), null);

            // then
            assertThat(client.eventHeads()).containsExactly(CONNECTED_HEAD);
            assertThat(rankingService.getActiveEmitterCount()).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("하트비트는 등록된 모든 emitter에 주석 이벤트를 보낸다")
    void sendHeartbeatSendsCommentToAllEmitters() throws IOException {
        // given
        TestSseEmitterHandler first = subscribeClient();
        TestSseEmitterHandler second = subscribeClient();

        // when
        rankingService.sendHeartbeat();

        // then
        assertThat(first.eventHeads()).containsExactly(CONNECTED_HEAD, HEARTBEAT_HEAD);
        assertThat(second.eventHeads()).containsExactly(CONNECTED_HEAD, HEARTBEAT_HEAD);
    }

    /** 최신 랭킹이 없는 상태로 구독하고 클라이언트 연결을 붙인다 */
    private TestSseEmitterHandler subscribeClient() throws IOException {
        return TestSseEmitterHandler.attach(rankingService.subscribe());
    }

    private MessageListener subscribeRankingChannel() {
        rankingService.initRedisSubscription();
        ArgumentCaptor<MessageListener> listener = ArgumentCaptor.forClass(MessageListener.class);
        verify(container).addMessageListener(listener.capture(), eq(new ChannelTopic(RANKING_CHANNEL)));
        return listener.getValue();
    }

    /** Redis 캐시는 JSON 직렬화기로 읽혀 DTO가 아니라 Map으로 들어온다 */
    @SuppressWarnings("unchecked")
    private Map<String, Object> cachedRanking() {
        return objectMapper.convertValue(RANKING, Map.class);
    }

    private static DefaultMessage rankingMessage(byte[] body) {
        return new DefaultMessage(RANKING_CHANNEL.getBytes(StandardCharsets.UTF_8), body);
    }
}
