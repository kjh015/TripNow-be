package com.traveler.member.global.outbox.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.traveler.member.global.outbox.entity.Outbox;
import com.traveler.member.global.outbox.enums.OutboxStatus;
import com.traveler.member.testsupport.IntegrationTestSupport;
import com.traveler.member.testsupport.ScheduledTaskPause;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 재시도 대상 조회(PESSIMISTIC_WRITE + SKIP LOCKED)가 다른 트랜잭션이 잠근 행을 기다리지 않고 건너뛰는지 확인한다.
 *
 * <p>재시도 스케줄러(3분 주기, 시작 직후 한 번 실행, 한도 5회)의 조회와 겹치면 테스트 행이 잠긴 것으로 보여 결과가 실행마다 달라지므로 테스트 동안
 * 예약 작업을 멈춘다. 행은 재시도 횟수를 한도보다 크게 두어 스케줄러가 가져가지 않게 한다.
 *
 * <p>member 쿼리는 FAILED 행을 재시도 횟수의 상한으로만 고르고 정렬하지 않는다. 다른 테스트가 남긴 FAILED 행이 함께 조회될 수 있으므로, 결과는
 * 순서나 정확한 ID가 아니라 개수와 겹침 여부로 확인한다.
 */
class OutboxRepositoryConcurrencyIntegrationTest extends IntegrationTestSupport {

    private static final int ROWS = 6;
    // 재시도 스케줄러의 한도(OutboxService.MAX_RETRY_COUNT = 5)보다 커서 스케줄러 조회에서 빠진다
    private static final int RETRY_COUNT = 100;
    private static final int MAX_RETRY = RETRY_COUNT + 1;
    // 1970년보다 먼저 만든 INIT 행은 없으므로 INIT 조건으로는 아무 행도 고르지 않는다
    private static final Instant INIT_THRESHOLD = Instant.EPOCH;
    private static final Duration NO_WAIT_LIMIT = Duration.ofSeconds(3);

    @Autowired
    private OutboxRepository outboxRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private TaskScheduler taskScheduler;

    private final List<Long> savedIds = new ArrayList<>();

    private ScheduledTaskPause scheduledTaskPause;

    @BeforeEach
    void setUp() throws InterruptedException {
        scheduledTaskPause = ScheduledTaskPause.pause(taskScheduler);
    }

    @AfterEach
    void tearDown() {
        try {
            outboxRepository.deleteAllById(savedIds);
        } finally {
            // 정리가 실패해도 스케줄러는 다시 돌린다. 멈춘 채로 두면 같은 컨텍스트의 다음 테스트가 예약 작업을 기다리다 실패한다
            // pause()가 실패했으면 멈춘 것이 없다
            if (scheduledTaskPause != null) {
                scheduledTaskPause.close();
            }
        }
    }

    @Test
    @DisplayName("다른 트랜잭션이 재처리 대상을 모두 잠그고 있으면 같은 조건의 조회는 기다리지 않고 빈 결과를 돌려준다")
    void secondQueryReturnsEmptyWithoutWaitingWhenAllRowsLocked() throws Exception {
        // given
        List<Long> rows = saveRetryableRows();

        // when
        LockedQueries result = queryWhileFirstHoldsLock(PageRequest.of(0, 1000));

        // then
        assertThat(result.firstHeldLockUntilSecondFinished()).isTrue();
        assertThat(result.secondElapsed()).isLessThan(NO_WAIT_LIMIT);
        assertThat(result.first()).containsAll(rows);
        assertThat(result.second()).isEmpty();
    }

    @Test
    @DisplayName("한 번에 가져오는 수가 대상보다 적으면 두 번째 조회는 기다리지 않고 잠기지 않은 다른 행을 가져간다")
    void secondQueryTakesUnlockedRowsWithoutWaitingWhenPageIsSmaller() throws Exception {
        // given
        saveRetryableRows();

        // when
        LockedQueries result = queryWhileFirstHoldsLock(PageRequest.of(0, ROWS / 2));

        // then
        // Slice는 다음 페이지가 있는지 보려고 한 행을 더 읽어 잠그므로, 첫 조회가 잠근 4행을 뺀 나머지가 두 번째 조회 대상이다
        assertThat(result.firstHeldLockUntilSecondFinished()).isTrue();
        assertThat(result.secondElapsed()).isLessThan(NO_WAIT_LIMIT);
        assertThat(result.first()).hasSize(ROWS / 2);
        assertThat(result.second()).isNotEmpty().doesNotContainAnyElementsOf(result.first());
    }

    private List<Long> saveRetryableRows() {
        List<Long> ids = IntStream.range(0, ROWS)
                .mapToObj(i -> outboxRepository
                        .save(Outbox.builder()
                                .eventId(UUID.randomUUID().toString())
                                .aggregateType("MEMBER")
                                .aggregateId(1L)
                                .eventType("CREATED")
                                .topic("test-topic")
                                .payload("{}")
                                .status(OutboxStatus.FAILED)
                                .retryCount(RETRY_COUNT)
                                .build())
                        .getId())
                .toList();
        savedIds.addAll(ids);
        return ids;
    }

    private List<Long> findRetryableIds(Pageable pageable) {
        return outboxRepository.findRetryableMessages(INIT_THRESHOLD, MAX_RETRY, pageable).stream()
                .map(Outbox::getId)
                .toList();
    }

    /** 첫 트랜잭션이 조회해 락을 잡은 채로 있는 동안 두 번째 트랜잭션이 같은 조건으로 조회한다. */
    private LockedQueries queryWhileFirstHoldsLock(Pageable pageable) throws Exception {
        CountDownLatch firstLocked = new CountDownLatch(1);
        CountDownLatch secondFinished = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<FirstQuery> first = executor.submit(() -> transactionTemplate.execute(status -> {
                List<Long> ids = findRetryableIds(pageable);
                firstLocked.countDown();
                // 두 번째 조회가 락에 막히면 끝나지 않으므로, 10초가 지나면 false로 커밋해 락을 푼다
                return new FirstQuery(ids, awaitQuietly(secondFinished));
            }));
            assertThat(firstLocked.await(10, TimeUnit.SECONDS)).isTrue();

            long start = System.nanoTime();
            List<Long> second = transactionTemplate.execute(status -> findRetryableIds(pageable));
            Duration secondElapsed = Duration.ofNanos(System.nanoTime() - start);
            secondFinished.countDown();

            FirstQuery firstQuery = first.get(20, TimeUnit.SECONDS);
            return new LockedQueries(firstQuery.ids(), second, secondElapsed, firstQuery.heldUntilSecondFinished());
        } finally {
            secondFinished.countDown();
            executor.shutdownNow();
        }
    }

    private static boolean awaitQuietly(CountDownLatch latch) {
        try {
            return latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private record FirstQuery(List<Long> ids, boolean heldUntilSecondFinished) {}

    private record LockedQueries(
            List<Long> first, List<Long> second, Duration secondElapsed, boolean firstHeldLockUntilSecondFinished) {}
}
