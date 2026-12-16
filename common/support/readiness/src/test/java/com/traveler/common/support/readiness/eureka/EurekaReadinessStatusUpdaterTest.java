package com.traveler.common.support.readiness.eureka;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.netflix.appinfo.ApplicationInfoManager;
import com.netflix.appinfo.InstanceInfo.InstanceStatus;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.LivenessState;
import org.springframework.boot.availability.ReadinessState;

class EurekaReadinessStatusUpdaterTest {

    private final ApplicationInfoManager manager = mock(ApplicationInfoManager.class);
    private final EurekaReadinessStatusUpdater updater = new EurekaReadinessStatusUpdater(
            new StaticListableBeanFactory(Map.of("manager", manager)).getBeanProvider(ApplicationInfoManager.class));

    @Test
    @DisplayName("readiness가 ACCEPTING_TRAFFIC이 되면 Eureka 상태를 UP으로 바꾼다")
    void acceptingTrafficMarksUp() {
        // when
        updater.onApplicationEvent(new AvailabilityChangeEvent<>(this, ReadinessState.ACCEPTING_TRAFFIC));

        // then
        verify(manager).setInstanceStatus(InstanceStatus.UP);
    }

    @Test
    @DisplayName("readiness가 REFUSING_TRAFFIC이 되면 Eureka 상태를 OUT_OF_SERVICE로 바꾼다")
    void refusingTrafficMarksOutOfService() {
        // when
        updater.onApplicationEvent(new AvailabilityChangeEvent<>(this, ReadinessState.REFUSING_TRAFFIC));

        // then
        verify(manager).setInstanceStatus(InstanceStatus.OUT_OF_SERVICE);
    }

    @Test
    @DisplayName("liveness 변경은 Eureka 상태에 반영하지 않는다")
    void ignoresLivenessChanges() {
        // when
        updater.onApplicationEvent(new AvailabilityChangeEvent<>(this, LivenessState.BROKEN));

        // then
        verify(manager, never()).setInstanceStatus(any());
    }

    @Test
    @DisplayName("Eureka 클라이언트가 꺼져 있으면(빈 없음) 아무것도 하지 않는다")
    void doesNothingWithoutEurekaClient() {
        // given
        EurekaReadinessStatusUpdater withoutEureka = new EurekaReadinessStatusUpdater(
                new StaticListableBeanFactory().getBeanProvider(ApplicationInfoManager.class));

        // when & then
        withoutEureka.onApplicationEvent(new AvailabilityChangeEvent<>(this, ReadinessState.ACCEPTING_TRAFFIC));
    }
}
