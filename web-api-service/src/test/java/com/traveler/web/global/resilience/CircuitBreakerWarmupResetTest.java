package com.traveler.web.global.resilience;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CircuitBreakerWarmupResetTest {

    @Test
    @DisplayName("웜업으로 열린 서킷을 닫고 집계를 비운다")
    void resetsCircuitOpenedDuringWarmup() {
        // given
        CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(CircuitBreakerConfig.custom()
                .slidingWindowSize(4)
                .minimumNumberOfCalls(2)
                .failureRateThreshold(50)
                .build());
        CircuitBreaker circuitBreaker = registry.circuitBreaker(DownstreamServiceNames.SEARCH);
        circuitBreaker.onError(0, TimeUnit.MILLISECONDS, new RuntimeException("warmup failure"));
        circuitBreaker.onError(0, TimeUnit.MILLISECONDS, new RuntimeException("warmup failure"));
        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        // when
        new CircuitBreakerWarmupReset(registry).resetAfterWarmup();

        // then
        assertThat(circuitBreaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(circuitBreaker.getMetrics().getNumberOfBufferedCalls()).isZero();
    }
}
