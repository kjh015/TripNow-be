package com.traveler.member.testsupport;

import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * {@code @Scheduled} 작업을 잠시 멈춘다. 스케줄러 스레드(Spring Boot 기본 크기 1)에 대기 작업을 넣어, 그 작업이 시작된 뒤로는 다른 예약 작업이
 * 돌지 않게 한다.
 *
 * <p>동시성 테스트가 확인하는 행·키를 예약 작업(Outbox 재시도 등)이 같은 순간 잠그면 결과가 실행마다 달라진다. 이를 막을 때만 쓰고,
 * {@link #close()}로 반드시 다시 돌린다.
 */
public final class ScheduledTaskPause implements AutoCloseable {

    private final CountDownLatch resume = new CountDownLatch(1);

    private ScheduledTaskPause() {}

    /** 실행 중인 예약 작업이 끝나 스케줄러 스레드가 대기 작업을 잡을 때까지 기다린다. */
    public static ScheduledTaskPause pause(TaskScheduler taskScheduler) throws InterruptedException {
        if (!(taskScheduler instanceof ThreadPoolTaskScheduler pool) || pool.getPoolSize() != 1) {
            throw new IllegalStateException("스케줄러 스레드가 하나일 때만 멈출 수 있다: " + taskScheduler);
        }
        ScheduledTaskPause pause = new ScheduledTaskPause();
        CountDownLatch paused = new CountDownLatch(1);
        taskScheduler.schedule(
                () -> {
                    paused.countDown();
                    try {
                        // close()를 부르지 못하고 끝나도 다른 테스트가 멈추지 않도록 한도를 둔다
                        pause.resume.await(60, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                },
                Instant.now());
        if (!paused.await(10, TimeUnit.SECONDS)) {
            pause.close();
            throw new IllegalStateException("10초 안에 스케줄러 스레드를 멈추지 못했다");
        }
        return pause;
    }

    @Override
    public void close() {
        resume.countDown();
    }
}
