package com.traveler.common.support.readiness.config;

import com.netflix.appinfo.ApplicationInfoManager;
import com.traveler.common.support.readiness.eureka.EurekaReadinessStatusUpdater;
import com.traveler.common.support.readiness.warmup.WarmupProperties;
import com.traveler.common.support.readiness.warmup.WarmupRunner;
import com.traveler.common.support.readiness.warmup.WarmupTask;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * 배포 직후의 첫 요청 실패를 막는 설정.
 * 웜업이 끝난 뒤에야 준비 완료(readiness)가 되고, 그때 Eureka 등록 상태도 UP이 된다.
 */
@AutoConfiguration
@EnableConfigurationProperties(WarmupProperties.class)
public class ReadinessSupportAutoConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "app.warmup", name = "enabled", havingValue = "true", matchIfMissing = true)
    public WarmupRunner warmupRunner(
            WarmupProperties properties, ObjectProvider<WarmupTask> tasks, Environment environment) {
        return new WarmupRunner(properties, tasks.orderedStream().toList(), environment);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "com.netflix.appinfo.ApplicationInfoManager")
    static class EurekaReadinessConfiguration {

        @Bean
        public EurekaReadinessStatusUpdater eurekaReadinessStatusUpdater(
                ObjectProvider<ApplicationInfoManager> applicationInfoManager) {
            return new EurekaReadinessStatusUpdater(applicationInfoManager);
        }
    }
}
