package com.traveler.web.global.resilience;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 웜업(WarmupRunner)이 남긴 서킷 브레이커 기록을 준비 완료 직전에 지운다.
 *
 * <p>웜업 1회차는 일부러 느린 첫 호출을 미리 치르는 요청이라 느린 호출·실패로 집계되기 쉽다. 그대로 두면 사용자 요청이 들어오자마자
 * 서킷이 열릴 수 있다. ApplicationReadyEvent는 웜업(ApplicationRunner)이 끝난 뒤, readiness가 ACCEPTING_TRAFFIC이 되기 전에 온다.
 *
 * <p>웜업을 끄면 지울 기록도 없으므로 등록하지 않는다
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "app.warmup", name = "enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class CircuitBreakerWarmupReset {

    private final CircuitBreakerRegistry circuitBreakerRegistry;

    @EventListener(ApplicationReadyEvent.class)
    public void resetAfterWarmup() {
        for (CircuitBreaker circuitBreaker : circuitBreakerRegistry.getAllCircuitBreakers()) {
            CircuitBreaker.Metrics metrics = circuitBreaker.getMetrics();
            log.info(
                    "[Warmup] Circuit breaker reset. service: {}, state: {}, calls: {}, failed: {}, slow: {}",
                    circuitBreaker.getName(),
                    circuitBreaker.getState(),
                    metrics.getNumberOfBufferedCalls(),
                    metrics.getNumberOfFailedCalls(),
                    metrics.getNumberOfSlowCalls());
            circuitBreaker.reset();
        }
    }
}
