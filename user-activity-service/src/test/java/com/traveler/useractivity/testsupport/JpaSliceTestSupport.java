package com.traveler.useractivity.testsupport;

import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.MySQLContainer;

/**
 * 리포지토리와 JPA 매핑만 올리는 슬라이스 테스트의 공통 설정.
 *
 * <p>네이티브 쿼리와 락 힌트는 DB마다 동작이 달라 운영과 같은 MySQL 컨테이너에서 돌린다. 컨테이너는 JVM당 한 번만 띄운다.
 * {@code @DataJpaTest}는 공통 모듈의 JpaConfig를 올리지 않으므로 생성·수정 시각을 채우는 auditing을 여기서 켠다.
 */
@Tag("integration")
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(JpaSliceTestSupport.AuditingConfig.class)
public abstract class JpaSliceTestSupport {

    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0");

    static {
        MYSQL.start();
    }

    @TestConfiguration
    @EnableJpaAuditing
    static class AuditingConfig {}
}
