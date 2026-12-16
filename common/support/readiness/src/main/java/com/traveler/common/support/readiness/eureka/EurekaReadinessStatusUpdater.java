package com.traveler.common.support.readiness.eureka;

import com.netflix.appinfo.ApplicationInfoManager;
import com.netflix.appinfo.InstanceInfo.InstanceStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.availability.AvailabilityChangeEvent;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.context.ApplicationListener;

/**
 * 준비 상태(readiness)를 Eureka 등록 상태에 반영한다.
 *
 * <p>Eureka 클라이언트는 웹 서버가 열리자마자 인스턴스를 등록하므로, 그대로 두면 웜업 전의 인스턴스로 요청이 간다.
 * 그래서 처음에는 STARTING으로 등록하고(readiness.yml의 eureka.instance.initial-status) readiness가
 * ACCEPTING_TRAFFIC이 되면 UP으로 바꾼다. 다른 서비스의 Eureka 클라이언트는 UP인 인스턴스로만 요청을 보낸다.
 */
public class EurekaReadinessStatusUpdater implements ApplicationListener<AvailabilityChangeEvent<?>> {

    private static final Logger log = LoggerFactory.getLogger(EurekaReadinessStatusUpdater.class);

    private final ObjectProvider<ApplicationInfoManager> applicationInfoManager;

    public EurekaReadinessStatusUpdater(ObjectProvider<ApplicationInfoManager> applicationInfoManager) {
        this.applicationInfoManager = applicationInfoManager;
    }

    @Override
    public void onApplicationEvent(AvailabilityChangeEvent<?> event) {
        if (!(event.getState() instanceof ReadinessState readiness)) {
            return;
        }
        // eureka.client.enabled=false(테스트 등)면 빈이 없다
        ApplicationInfoManager manager = applicationInfoManager.getIfAvailable();
        if (manager == null) {
            return;
        }
        InstanceStatus status =
                readiness == ReadinessState.ACCEPTING_TRAFFIC ? InstanceStatus.UP : InstanceStatus.OUT_OF_SERVICE;
        manager.setInstanceStatus(status);
        log.info("[Readiness] readiness={} eurekaStatus={}", readiness, status);
    }
}
