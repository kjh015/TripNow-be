package com.traveler.common.support.readiness.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.traveler.common.support.readiness.eureka.EurekaReadinessStatusUpdater;
import com.traveler.common.support.readiness.warmup.WarmupRunner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ReadinessSupportAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ReadinessSupportAutoConfiguration.class));

    @Test
    @DisplayName("기본으로 웜업 실행기와 Eureka 상태 반영 리스너를 등록한다")
    void registersBeansByDefault() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(WarmupRunner.class);
            assertThat(context).hasSingleBean(EurekaReadinessStatusUpdater.class);
        });
    }

    @Test
    @DisplayName("app.warmup.enabled=false면 웜업 실행기를 등록하지 않는다")
    void skipsWarmupWhenDisabled() {
        runner.withPropertyValues("app.warmup.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(WarmupRunner.class));
    }

    @Test
    @DisplayName("Eureka 클라이언트가 클래스패스에 없으면 상태 반영 리스너를 등록하지 않는다")
    void skipsEurekaListenerWithoutEurekaClient() {
        runner.withClassLoader(new FilteredClassLoader("com.netflix.appinfo")).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(EurekaReadinessStatusUpdater.class);
        });
    }
}
