package com.traveler.post.domain.post.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.traveler.post.testsupport.IntegrationTestSupport;
import com.traveler.post.testsupport.ScheduledTaskPause;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.TaskScheduler;

/**
 * 통계 동기화 락(Redis SET NX + 토큰을 확인하는 해제 스크립트)이 동시 획득을 하나로 막고, 남의 토큰으로는 풀리지 않는지 확인한다.
 *
 * <p>통계 동기화 스케줄러(5초 주기)가 같은 락 키를 잡았다 놓으므로, 테스트 동안 예약 작업을 멈추고 시작 전에 키를 비운다.
 */
class PostStatsSyncRepositoryConcurrencyIntegrationTest extends IntegrationTestSupport {

    private static final int THREADS = 10;
    private static final String SYNC_LOCK_KEY = "post:view_count:flush_lock";
    private static final Duration LOCK_TTL = Duration.ofSeconds(30);

    @Autowired
    private PostStatsSyncRepository postStatsSyncRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private TaskScheduler taskScheduler;

    private ScheduledTaskPause scheduledTaskPause;

    @BeforeEach
    void setUp() throws InterruptedException {
        scheduledTaskPause = ScheduledTaskPause.pause(taskScheduler);
        redisTemplate.delete(SYNC_LOCK_KEY);
    }

    @AfterEach
    void tearDown() {
        try {
            redisTemplate.delete(SYNC_LOCK_KEY);
        } finally {
            // 정리가 실패해도 스케줄러는 다시 돌린다. 멈춘 채로 두면 같은 컨텍스트의 다음 테스트가 예약 작업을 기다리다 실패한다
            // pause()가 실패했으면 멈춘 것이 없다
            if (scheduledTaskPause != null) {
                scheduledTaskPause.close();
            }
        }
    }

    @Test
    @DisplayName("여러 스레드가 동시에 동기화 락을 잡으려 하면 토큰을 받는 스레드는 하나뿐이다")
    void onlyOneThreadAcquiresLockConcurrently() throws Exception {
        // given
        Callable<String> acquire = () -> postStatsSyncRepository.tryAcquireSyncLock(LOCK_TTL);

        // when
        List<String> tokens = runConcurrently(acquire);

        // then
        List<String> acquired = tokens.stream().filter(Objects::nonNull).toList();
        assertThat(acquired).hasSize(1);
        assertThat(redisTemplate.opsForValue().get(SYNC_LOCK_KEY)).isEqualTo(acquired.getFirst());
    }

    @Test
    @DisplayName("다른 토큰으로 해제하면 락이 남아 있어 다시 획득할 수 없다")
    void releaseWithOtherTokenKeepsLock() {
        // given
        String token = postStatsSyncRepository.tryAcquireSyncLock(LOCK_TTL);

        // when
        postStatsSyncRepository.releaseSyncLock(UUID.randomUUID().toString());

        // then
        assertThat(postStatsSyncRepository.tryAcquireSyncLock(LOCK_TTL)).isNull();
        assertThat(redisTemplate.opsForValue().get(SYNC_LOCK_KEY)).isEqualTo(token);
    }

    @Test
    @DisplayName("자기 토큰으로 해제하면 락이 풀려 다시 획득할 수 있다")
    void releaseWithOwnTokenAllowsReacquire() {
        // given
        String token = postStatsSyncRepository.tryAcquireSyncLock(LOCK_TTL);

        // when
        postStatsSyncRepository.releaseSyncLock(token);

        // then
        String reacquired = postStatsSyncRepository.tryAcquireSyncLock(LOCK_TTL);
        assertThat(reacquired).isNotNull().isNotEqualTo(token);
    }

    /** 모든 스레드를 동시에 출발시키고, 각 작업의 반환값을 모아 돌려준다. */
    private static <T> List<T> runConcurrently(Callable<T> task) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<T>> futures = IntStream.range(0, THREADS)
                    .mapToObj(i -> executor.submit(() -> {
                        start.await(10, TimeUnit.SECONDS);
                        return task.call();
                    }))
                    .toList();
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(10, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }
}
