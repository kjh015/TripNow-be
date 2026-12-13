package com.traveler.useractivity.domain.process.dedup.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.traveler.useractivity.testsupport.IntegrationTestSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 중복 제거 기록(Redis SET NX)이 같은 키의 동시 저장 중 하나만 최초로 인정하는지 확인한다.
 *
 * <p>다른 테스트나 파이프라인이 남긴 키와 겹치지 않도록 중복 키에 테스트마다 새 UUID를 붙인다.
 */
class DedupHistoryRepositoryConcurrencyIntegrationTest extends IntegrationTestSupport {

    private static final int THREADS = 10;
    private static final Long RULE_ID = 1L;
    private static final long TTL_SECONDS = 60;

    @Autowired
    private DedupHistoryRepository dedupHistoryRepository;

    @Test
    @DisplayName("같은 규칙과 키로 동시에 저장하면 true는 하나이고 나머지는 모두 false다")
    void onlyOneSaveSucceedsForSameKey() throws Exception {
        // given
        String dedupKey = "action:click|user_id:" + UUID.randomUUID();

        // when
        List<Boolean> results =
                runConcurrently(i -> dedupHistoryRepository.saveIfAbsent(RULE_ID, dedupKey, TTL_SECONDS));

        // then
        assertThat(results).filteredOn(Boolean::booleanValue).hasSize(1);
        assertThat(results).filteredOn(saved -> !saved).hasSize(THREADS - 1);
    }

    @Test
    @DisplayName("서로 다른 키로 동시에 저장하면 모두 true다")
    void allSavesSucceedForDifferentKeys() throws Exception {
        // given
        String keyPrefix = "action:click|user_id:" + UUID.randomUUID() + "-";

        // when
        List<Boolean> results =
                runConcurrently(i -> dedupHistoryRepository.saveIfAbsent(RULE_ID, keyPrefix + i, TTL_SECONDS));

        // then
        assertThat(results).hasSize(THREADS).containsOnly(true);
    }

    /** 모든 스레드를 동시에 출발시키고, 각 작업의 반환값을 모아 돌려준다. */
    private static List<Boolean> runConcurrently(IntFunction<Boolean> task) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<Boolean>> futures = IntStream.range(0, THREADS)
                    .mapToObj(i -> executor.submit(() -> {
                        start.await(10, TimeUnit.SECONDS);
                        return task.apply(i);
                    }))
                    .toList();
            start.countDown();
            List<Boolean> results = new ArrayList<>();
            for (Future<Boolean> future : futures) {
                results.add(future.get(10, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }
}
