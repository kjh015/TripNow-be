package com.traveler.common.support.readiness.warmup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;

class WarmupRunnerTest {

    private HttpServer server;
    // 느린 요청이 다음 요청을 막지 않도록 요청마다 스레드를 쓴다
    private final ExecutorService serverExecutor = Executors.newCachedThreadPool();
    private final List<String> received = new CopyOnWriteArrayList<>();
    private volatile int responseStatus = 200;

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            received.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + " role="
                    + exchange.getRequestHeaders().getFirst("X-User-Roles"));
            exchange.sendResponseHeaders(responseStatus, -1);
            exchange.close();
        });
        server.setExecutor(serverExecutor);
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
        serverExecutor.shutdownNow();
    }

    @Test
    @DisplayName("경로마다 설정한 횟수만큼 헤더를 붙여 자기 자신에게 GET을 보낸다")
    void sendsGetRequestsWithHeadersForEachIteration() {
        // given
        WarmupProperties properties = properties(List.of("/a?x=1", "/b"), 2);
        properties.setHeaders(Map.of("X-User-Roles", "ROLE_ADMIN"));
        WarmupRunner runner = new WarmupRunner(properties, List.of(), environmentWithPort());

        // when
        runner.run(new DefaultApplicationArguments());

        // then
        assertThat(received)
                .containsExactly(
                        "GET /a?x=1 role=ROLE_ADMIN",
                        "GET /b role=ROLE_ADMIN",
                        "GET /a?x=1 role=ROLE_ADMIN",
                        "GET /b role=ROLE_ADMIN");
    }

    @Test
    @DisplayName("작업이 예외를 던지거나 응답이 5xx여도 기동을 막지 않고 끝까지 돈다")
    void continuesWhenTaskFailsOrResponseIsError() {
        // given
        responseStatus = 500;
        AtomicInteger calls = new AtomicInteger();
        WarmupTask failing = task("failing", () -> {
            calls.incrementAndGet();
            throw new IllegalStateException("boom");
        });
        WarmupRunner runner = new WarmupRunner(properties(List.of("/a"), 3), List.of(failing), environmentWithPort());

        // when & then
        assertThatCode(() -> runner.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
        assertThat(calls).hasValue(3);
        assertThat(received).hasSize(3);
    }

    @Test
    @DisplayName("서버 포트를 알 수 없으면 HTTP 요청은 건너뛰고 작업만 실행한다")
    void skipsHttpWhenServerPortIsUnknown() {
        // given
        AtomicInteger calls = new AtomicInteger();
        WarmupRunner runner = new WarmupRunner(
                properties(List.of("/a"), 2), List.of(task("count", calls::incrementAndGet)), new MockEnvironment());

        // when
        runner.run(new DefaultApplicationArguments());

        // then
        assertThat(calls).hasValue(2);
        assertThat(received).isEmpty();
    }

    @Test
    @DisplayName("전체 시간 상한을 넘으면 남은 단계를 건너뛴다")
    void stopsWhenMaxDurationExceeded() {
        // given
        AtomicInteger calls = new AtomicInteger();
        WarmupTask slow = task("slow", () -> {
            calls.incrementAndGet();
            Thread.sleep(150);
        });
        WarmupProperties properties = properties(List.of("/a"), 5);
        properties.setMaxDuration(Duration.ofMillis(100));
        WarmupRunner runner = new WarmupRunner(properties, List.of(slow), environmentWithPort());

        // when
        runner.run(new DefaultApplicationArguments());

        // then
        assertThat(calls).hasValue(1);
        assertThat(received).isEmpty();
    }

    @Test
    @DisplayName("응답이 요청 대기 시간을 넘으면 그 요청만 실패로 두고 다음 요청으로 넘어간다")
    void timesOutSlowRequest() {
        // given
        server.createContext("/slow", exchange -> {
            received.add("GET /slow");
            try {
                Thread.sleep(1_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        WarmupProperties properties = properties(List.of("/slow", "/b"), 1);
        properties.setRequestTimeout(Duration.ofMillis(200));
        WarmupRunner runner = new WarmupRunner(properties, List.of(), environmentWithPort());

        // when
        long start = System.nanoTime();
        runner.run(new DefaultApplicationArguments());
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        // then
        assertThat(received).containsExactly("GET /slow", "GET /b role=null");
        assertThat(elapsedMs).isLessThan(1_000);
    }

    @Test
    @DisplayName("응답 본문이 끝나지 않는 스트리밍 응답도 요청 대기 시간 안에 끊고 다음 요청으로 넘어간다")
    void timesOutStreamingResponseBody() {
        // given: 헤더와 첫 데이터는 바로 보내고 본문은 닫지 않는다(SSE처럼)
        server.createContext("/stream", exchange -> {
            received.add("GET /stream");
            exchange.sendResponseHeaders(200, 0);
            try {
                exchange.getResponseBody().write("data: hello\n\n".getBytes(StandardCharsets.UTF_8));
                exchange.getResponseBody().flush();
                Thread.sleep(5_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException ignored) {
                // 클라이언트가 요청을 끊으면 쓰기가 실패한다
            } finally {
                exchange.close();
            }
        });
        WarmupProperties properties = properties(List.of("/stream", "/b"), 1);
        properties.setRequestTimeout(Duration.ofMillis(300));
        WarmupRunner runner = new WarmupRunner(properties, List.of(), environmentWithPort());

        // when
        long start = System.nanoTime();
        runner.run(new DefaultApplicationArguments());
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        // then
        assertThat(received).containsExactly("GET /stream", "GET /b role=null");
        // 서버는 본문을 5초 동안 열어 둔다. 그보다 훨씬 빨리 끝나면 본문 대기에서 끊은 것이다(첫 HttpClient 생성 비용은 여유로 둔다)
        assertThat(elapsedMs).isLessThan(4_000);
    }

    private MockEnvironment environmentWithPort() {
        return new MockEnvironment()
                .withProperty(
                        WarmupRunner.LOCAL_SERVER_PORT,
                        String.valueOf(server.getAddress().getPort()));
    }

    private static WarmupProperties properties(List<String> paths, int iterations) {
        WarmupProperties properties = new WarmupProperties();
        properties.setPaths(paths);
        properties.setIterations(iterations);
        properties.setRequestTimeout(Duration.ofSeconds(2));
        properties.setMaxDuration(Duration.ofSeconds(10));
        return properties;
    }

    private static WarmupTask task(String name, ThrowingRunnable body) {
        return new WarmupTask() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public void run() throws Exception {
                body.run();
            }
        };
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
