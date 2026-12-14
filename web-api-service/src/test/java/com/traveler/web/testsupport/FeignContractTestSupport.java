package com.traveler.web.testsupport;

import com.traveler.common.core.response.ApiResponse;
import com.traveler.web.domain.member.client.MemberClient;
import com.traveler.web.domain.post.client.PostClient;
import com.traveler.web.domain.search.client.PostSearchClient;
import com.traveler.web.global.resilience.DownstreamCircuitBreakerConfig;
import io.github.resilience4j.springboot3.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration;
import io.github.resilience4j.springboot3.timelimiter.autoconfigure.TimeLimiterAutoConfiguration;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JAutoConfiguration;
import org.springframework.cloud.contract.stubrunner.spring.AutoConfigureStubRunner;
import org.springframework.cloud.contract.stubrunner.spring.StubRunnerProperties;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Feign 계약 소비자 테스트의 공통 기반. 제공자(member·post·search)가 계약으로 만든 스텁 jar를 테스트 클래스패스에서 읽어(build.gradle의
 * contractStubs 의존) Stub Runner가 띄우고, 실제 Feign 스택(FeignClientConfig의 디코더·에러 디코더·인증 헤더 인터셉터, application.yml이 켜는 서킷
 * 브레이커)으로 호출한다. 세 클라이언트를 한 컨텍스트에 올려 테스트 클래스끼리 컨텍스트와 스텁 서버를 함께 쓴다. Docker가 필요 없어 test에서 돈다.
 */
@SpringBootTest(
        classes = FeignContractTestSupport.FeignContractTestConfig.class,
        properties = {
            // url을 주면 Eureka·로드밸런서 없이 Stub Runner가 띄운 스텁으로 바로 호출한다
            "spring.cloud.openfeign.client.config.MemberClient.url=http://localhost:${stubrunner.runningstubs.member-service.port}",
            "spring.cloud.openfeign.client.config.PostClient.url=http://localhost:${stubrunner.runningstubs.post-service.port}",
            "spring.cloud.openfeign.client.config.SearchPostClient.url=http://localhost:${stubrunner.runningstubs.search-service.port}"
        })
@AutoConfigureStubRunner(
        ids = {
            "com.traveler:member-service:+:stubs",
            "com.traveler:post-service:+:stubs",
            "com.traveler:search-service:+:stubs"
        },
        stubsMode = StubRunnerProperties.StubsMode.CLASSPATH)
// @SpringBootTest에도 들어 있지만 직접 붙인다. Boot의 TestTypeExcludeFilter는 바깥 클래스에 직접 붙은 @ExtendWith나 @Test 메서드로 테스트 클래스를 알아보고
// 그 안의 중첩 설정을 컴포넌트 스캔에서 뺀다. 이 클래스에는 @Test가 없어, 없으면 앱 전체를 띄우는 테스트의 스캔에 FeignContractTestConfig가 잡혀 Feign 클라이언트가
// 두 번 등록된다
@ExtendWith(SpringExtension.class)
public abstract class FeignContractTestSupport {

    @Configuration
    @ImportAutoConfiguration({
        JacksonAutoConfiguration.class,
        HttpMessageConvertersAutoConfiguration.class,
        FeignAutoConfiguration.class,
        CircuitBreakerAutoConfiguration.class,
        TimeLimiterAutoConfiguration.class,
        Resilience4JAutoConfiguration.class
    })
    @EnableFeignClients(clients = {MemberClient.class, PostClient.class, PostSearchClient.class})
    @Import(DownstreamCircuitBreakerConfig.class)
    static class FeignContractTestConfig {}

    /** 계약의 성공 응답 공통 필드(SuccessCode.OK)를 계약 파일과 같은 값으로 적는다. */
    protected static <T> ApiResponse<T> ok(T result) {
        return new ApiResponse<>(true, "COMMON200_1", "요청이 정상적으로 처리되었습니다.", result);
    }
}
