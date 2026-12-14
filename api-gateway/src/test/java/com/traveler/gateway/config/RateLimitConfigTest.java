package com.traveler.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.traveler.common.core.auth.UserContext;
import com.traveler.gateway.support.auth.AuthContextManager;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

class RateLimitConfigTest {

    private final AuthContextManager authContextManager = new AuthContextManager();
    private final RateLimitConfig config = new RateLimitConfig();
    private final KeyResolver ipKeyResolver = config.ipKeyResolver();
    private final KeyResolver userOrIpKeyResolver = config.userOrIpKeyResolver(authContextManager);

    @Test
    @DisplayName("IP 키는 X-Forwarded-For의 마지막 값(ALB가 붙인 값)을 쓰고, 클라이언트가 앞에 넣은 값은 무시한다")
    void ipKeyUsesLastForwardedValue() {
        // when
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/auth/login").header("X-Forwarded-For", "6.6.6.6, 10.0.0.5"));

        // then
        assertThat(ipKeyResolver.resolve(exchange).block()).isEqualTo("ip:10.0.0.5");
    }

    @Test
    @DisplayName("인증된 요청은 userId를 키로 쓴다")
    void userKeyWhenAuthenticated() {
        // given
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/likes").header("X-Forwarded-For", "10.0.0.5"));
        authContextManager.storeAuthenticatedUser(exchange, UserContext.of(42L, List.of("ROLE_USER"), "at"));

        // when & then
        assertThat(userOrIpKeyResolver.resolve(exchange).block()).isEqualTo("user:42");
    }

    @Test
    @DisplayName("인증 정보가 없으면 IP를 키로 쓴다")
    void ipKeyWhenAnonymous() {
        // when
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/likes").header("X-Forwarded-For", "10.0.0.5"));

        // then
        assertThat(userOrIpKeyResolver.resolve(exchange).block()).isEqualTo("ip:10.0.0.5");
    }

    @Test
    @DisplayName("인증 정보·헤더가 없어도 키가 비지 않는다 (빈 키는 403)")
    void keyIsNeverEmpty() {
        // when
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/v1/likes"));

        // then
        assertThat(ipKeyResolver.resolve(exchange).block()).isNotBlank();
        assertThat(userOrIpKeyResolver.resolve(exchange).block()).isNotBlank();
    }
}
