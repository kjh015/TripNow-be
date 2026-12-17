package com.traveler.common.support.readiness.warmup;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;

/**
 * 기동 직후, 요청을 받기 전에 주요 경로를 미리 실행한다.
 *
 * <p>배포 직후의 첫 요청은 지연 초기화(첫 호출 때 만드는 객체), JIT 컴파일 전의 느린 실행, 스왑으로 밀려난 메모리 다시 읽기가 겹쳐
 * web-api의 하위 서비스 호출 제한 시간(기본 1.5초)을 넘기 쉽다. 이 비용을 사용자 요청 대신 웜업 요청이 치르게 한다.
 *
 * <p>ApplicationRunner는 웹 서버가 열린 뒤, 준비 상태(readiness)가 ACCEPTING_TRAFFIC으로 바뀌기 전에 실행된다.
 * 그래서 웜업이 끝날 때까지 readiness 헬스체크는 503이고, Eureka 등록 상태도 UP이 아니다({@code EurekaReadinessStatusUpdater}).
 *
 * <p>웜업은 기동을 막지 않는다. 요청·작업이 실패하거나 시간 상한을 넘으면 로그만 남기고 다음으로 넘어간다.
 */
public class WarmupRunner implements ApplicationRunner, Ordered {

    private static final Logger log = LoggerFactory.getLogger(WarmupRunner.class);

    static final String LOCAL_SERVER_PORT = "local.server.port";

    private final WarmupProperties properties;
    private final List<WarmupTask> tasks;
    private final Environment environment;

    public WarmupRunner(WarmupProperties properties, List<WarmupTask> tasks, Environment environment) {
        this.properties = properties;
        this.tasks = List.copyOf(tasks);
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<String> paths = properties.getPaths();
        String port = environment.getProperty(LOCAL_SERVER_PORT);
        if (port == null && !paths.isEmpty()) {
            log.warn("[Warmup] Web server port not found. HTTP warmup skipped. paths={}", paths.size());
            paths = List.of();
        }
        if (tasks.isEmpty() && paths.isEmpty()) {
            return;
        }

        long startNanos = System.nanoTime();
        long deadline = startNanos + properties.getMaxDuration().toNanos();
        log.info(
                "[Warmup] Start. tasks={} paths={} iterations={} maxDurationMs={}",
                tasks.size(),
                paths.size(),
                properties.getIterations(),
                properties.getMaxDuration().toMillis());

        Result result = new Result();
        HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.getRequestTimeout())
                .build();
        try {
            // 회차 단위로 돈다. 시간 상한에 걸려도 모든 경로가 최소 한 번은 실행되도록 첫 회차를 먼저 끝낸다
            for (int round = 1; round <= properties.getIterations(); round++) {
                if (!runRound(round, client, port, paths, deadline, result)) {
                    break;
                }
            }
        } finally {
            // close()는 진행 중인 요청이 끝날 때까지 기다린다. 시간 초과로 버린 요청이 남아 있을 수 있어 즉시 닫는다
            client.shutdownNow();
        }

        log.info(
                "[Warmup] Done. totalMs={} steps={} failures={} timedOut={}",
                elapsedMs(startNanos),
                result.steps,
                result.failures,
                result.timedOut);
    }

    /**
     * 한 회차: 작업을 모두 실행한 뒤 경로를 모두 호출한다.
     *
     * @return 다음 회차로 넘어가도 되면 true. 시간 상한을 넘었거나 종료 중이면 false
     */
    private boolean runRound(
            int round, HttpClient client, String port, List<String> paths, long deadline, Result result) {
        for (WarmupTask task : tasks) {
            if (expired(deadline, result)) {
                return false;
            }
            runTask(task, round, result);
        }
        for (String path : paths) {
            if (expired(deadline, result)) {
                return false;
            }
            if (!sendRequest(client, port, path, round, deadline, result)) {
                return false;
            }
        }
        return true;
    }

    private void runTask(WarmupTask task, int round, Result result) {
        long t0 = System.nanoTime();
        result.steps++;
        try {
            task.run();
            log.info("[Warmup] task={} round={} latencyMs={}", task.name(), round, elapsedMs(t0));
        } catch (Exception e) {
            result.failures++;
            log.warn(
                    "[Warmup] task={} round={} latencyMs={} failed: {}",
                    task.name(),
                    round,
                    elapsedMs(t0),
                    e.toString());
        }
    }

    /**
     * 요청 하나를 보내고 응답 본문까지 받는다.
     *
     * <p>{@code HttpRequest.timeout}은 응답 헤더를 받을 때까지만 적용된다(JDK 21). SSE처럼 본문이 끝나지 않는 응답도 대기
     * 시간 안에 끊도록 응답 전체를 기다리는 시간을 따로 제한한다.
     *
     * @return 계속 진행해도 되면 true. 스레드가 인터럽트되면(종료 중) false
     */
    private boolean sendRequest(HttpClient client, String port, String path, int round, long deadline, Result result) {
        Duration timeout = remainingOrTimeout(deadline);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(timeout)
                .GET();
        properties.getHeaders().forEach(builder::header);

        long t0 = System.nanoTime();
        result.steps++;
        CompletableFuture<HttpResponse<Void>> response =
                client.sendAsync(builder.build(), HttpResponse.BodyHandlers.discarding());
        try {
            int status = response.get(timeout.toNanos(), TimeUnit.NANOSECONDS).statusCode();
            if (status >= 400) {
                result.failures++;
                log.warn("[Warmup] GET {} round={} status={} latencyMs={}", path, round, status, elapsedMs(t0));
            } else {
                log.info("[Warmup] GET {} round={} status={} latencyMs={}", path, round, status, elapsedMs(t0));
            }
            return true;
        } catch (InterruptedException e) {
            response.cancel(true);
            Thread.currentThread().interrupt();
            result.failures++;
            log.warn("[Warmup] Interrupted. GET {} round={}", path, round);
            return false;
        } catch (TimeoutException e) {
            response.cancel(true);
            result.failures++;
            log.warn(
                    "[Warmup] GET {} round={} latencyMs={} failed: response not completed within {}ms",
                    path,
                    round,
                    elapsedMs(t0),
                    timeout.toMillis());
            return true;
        } catch (ExecutionException e) {
            result.failures++;
            log.warn(
                    "[Warmup] GET {} round={} latencyMs={} failed: {}",
                    path,
                    round,
                    elapsedMs(t0),
                    String.valueOf(e.getCause()));
            return true;
        }
    }

    /** 요청 하나의 대기 시간. 남은 시간이 더 짧으면 남은 시간까지만 기다린다 */
    private Duration remainingOrTimeout(long deadline) {
        Duration remaining = Duration.ofNanos(Math.max(deadline - System.nanoTime(), 1_000_000L));
        Duration timeout = properties.getRequestTimeout();
        return remaining.compareTo(timeout) < 0 ? remaining : timeout;
    }

    private boolean expired(long deadline, Result result) {
        if (System.nanoTime() - deadline >= 0) {
            result.timedOut = true;
            log.warn(
                    "[Warmup] Max duration exceeded. Remaining steps skipped. maxDurationMs={}",
                    properties.getMaxDuration().toMillis());
            return true;
        }
        return false;
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    @Override
    public int getOrder() {
        // 다른 ApplicationRunner(초기 데이터 적재 등)가 끝난 뒤에 데운다
        return Ordered.LOWEST_PRECEDENCE;
    }

    private static final class Result {
        private int steps;
        private int failures;
        private boolean timedOut;
    }
}
