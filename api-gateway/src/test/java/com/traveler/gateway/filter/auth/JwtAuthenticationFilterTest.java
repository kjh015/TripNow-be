package com.traveler.gateway.filter.auth;

import static com.traveler.gateway.testsupport.TestJwks.jwkSet;
import static com.traveler.gateway.testsupport.TestJwks.publicJwk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.traveler.common.core.auth.AuthConstants;
import com.traveler.gateway.exception.ApiGatewayNoStackException;
import com.traveler.gateway.exception.code.ApiGatewayErrorCode;
import com.traveler.gateway.support.auth.AuthContextManager;
import com.traveler.gateway.support.auth.JwtTokenProvider;
import com.traveler.gateway.support.auth.TokenBlacklistValidator;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import java.security.KeyPair;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

class JwtAuthenticationFilterTest {

    private static final KeyPair KEY_PAIR = Jwts.SIG.ES256.keyPair().build();
    private static final String KID = "test-v1";

    private final TokenBlacklistValidator blacklistValidator = mock(TokenBlacklistValidator.class);
    private final GatewayFilter filter = createFilter(blacklistValidator);
    private final AtomicReference<HttpHeaders> downstream = new AtomicReference<>();
    private final GatewayFilterChain chain = exchange -> {
        downstream.set(exchange.getRequest().getHeaders());
        return Mono.empty();
    };

    private static GatewayFilter createFilter(TokenBlacklistValidator blacklistValidator) {
        return new JwtAuthenticationFilter(
                        new JwtTokenProvider(jwkSet(publicJwk(KEY_PAIR, KID))),
                        new AuthContextManager(),
                        blacklistValidator)
                .apply(new JwtAuthenticationFilter.Config());
    }

    @Test
    @DisplayName("액세스 토큰은 통과하고, 위조 X-User-Id 대신 토큰의 sub가 전달된다")
    void accessTokenOverridesForgedUserId() {
        // given
        String token = token(AuthConstants.TOKEN_TYPE_ACCESS, List.of("ROLE_USER"));
        given(blacklistValidator.checkBlacklist(token)).willReturn(Mono.empty());
        MockServerWebExchange exchange = exchange(MockServerHttpRequest.get("/api/v1/posts")
                .header(AuthConstants.AUTHORIZATION_HEADER, AuthConstants.BEARER_PREFIX + token)
                .header(AuthConstants.X_USER_ID, "999"));

        // when
        filter.filter(exchange, chain).block();

        // then
        assertThat(downstream.get().get(AuthConstants.X_USER_ID)).containsExactly("42");
        assertThat(downstream.get().get(AuthConstants.X_USER_ROLES)).containsExactly("ROLE_USER");
        assertThat(downstream.get().get(AuthConstants.X_ACCESS_TOKEN)).containsExactly(token);
    }

    @Test
    @DisplayName("헤더 제거 필터와 함께 실행되면 권한이 없는 토큰에 위조 X-User-Roles가 남지 않는다")
    void forgedRolesRemovedWhenTokenHasNoRoles() {
        // given
        String token = token(AuthConstants.TOKEN_TYPE_ACCESS, List.of());
        given(blacklistValidator.checkBlacklist(token)).willReturn(Mono.empty());
        MockServerWebExchange exchange = exchange(MockServerHttpRequest.get("/api/v1/posts")
                .header(AuthConstants.AUTHORIZATION_HEADER, AuthConstants.BEARER_PREFIX + token)
                .header(AuthConstants.X_USER_ROLES, "ROLE_ADMIN"));

        // when
        new InternalHeaderStripFilter()
                .filter(exchange, stripped -> filter.filter(stripped, chain))
                .block();

        // then
        assertThat(downstream.get().get(AuthConstants.X_USER_ID)).containsExactly("42");
        assertThat(downstream.get()).doesNotContainKey(AuthConstants.X_USER_ROLES);
    }

    @Test
    @DisplayName("리프레시 토큰으로 인증 라우트를 호출하면 INVALID_TOKEN_TYPE")
    void refreshTokenRejected() {
        // given
        String token = token(AuthConstants.TOKEN_TYPE_REFRESH, List.of("ROLE_USER"));
        given(blacklistValidator.checkBlacklist(token)).willReturn(Mono.empty());

        // when & then
        assertErrorCode(bearer(token), ApiGatewayErrorCode.INVALID_TOKEN_TYPE);
    }

    @Test
    @DisplayName("type 클레임이 없는 토큰은 INVALID_TOKEN_TYPE")
    void tokenWithoutTypeRejected() {
        // given
        String token = token(null, List.of("ROLE_USER"));
        given(blacklistValidator.checkBlacklist(token)).willReturn(Mono.empty());

        // when & then
        assertErrorCode(bearer(token), ApiGatewayErrorCode.INVALID_TOKEN_TYPE);
    }

    @Test
    @DisplayName("Authorization 헤더가 없으면 JWT_NOT_FOUND")
    void missingAuthorizationHeader() {
        // when & then
        assertErrorCode(MockServerHttpRequest.get("/api/v1/posts"), ApiGatewayErrorCode.JWT_NOT_FOUND);
    }

    private void assertErrorCode(MockServerHttpRequest.BaseBuilder<?> request, ApiGatewayErrorCode expected) {
        assertThatThrownBy(() -> filter.filter(exchange(request), chain).block())
                .isInstanceOfSatisfying(ApiGatewayNoStackException.class, e -> assertThat(e.getCode())
                        .isEqualTo(expected));
        assertThat(downstream.get()).isNull();
    }

    private static MockServerHttpRequest.BaseBuilder<?> bearer(String token) {
        return MockServerHttpRequest.get("/api/v1/posts")
                .header(AuthConstants.AUTHORIZATION_HEADER, AuthConstants.BEARER_PREFIX + token);
    }

    private static MockServerWebExchange exchange(MockServerHttpRequest.BaseBuilder<?> request) {
        return MockServerWebExchange.from(request);
    }

    private static String token(String type, List<String> roles) {
        Instant now = Instant.now();
        JwtBuilder builder = Jwts.builder()
                .header()
                .keyId(KID)
                .and()
                .subject("42")
                .claim(AuthConstants.CLAIM_ROLES, roles)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(600)))
                .signWith(KEY_PAIR.getPrivate(), Jwts.SIG.ES256);
        if (type != null) {
            builder.claim(AuthConstants.CLAIM_TOKEN_TYPE, type);
        }
        return builder.compact();
    }
}
