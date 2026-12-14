package com.traveler.gateway.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.traveler.gateway.exception.ApiGatewayException;
import com.traveler.gateway.exception.ApiGatewayNoStackException;
import com.traveler.gateway.exception.code.ApiGatewayErrorCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import reactor.core.publisher.Mono;

@ExtendWith(MockitoExtension.class)
class TokenBlacklistValidatorTest {

    // "blacklist:" + SHA-256("token")의 16진수 문자열
    private static final String BLACKLIST_KEY =
            "blacklist:3c469e9d6c5875d37a43f353d4f88e61fcf812c66eee3457465a40b0da4153e0";

    @Mock
    private ReactiveRedisTemplate<String, String> redisTemplate;

    @InjectMocks
    private TokenBlacklistValidator validator;

    @Test
    @DisplayName("블랙리스트에 없으면 통과한다")
    void passesWhenNotBlacklisted() {
        // given
        given(redisTemplate.hasKey(BLACKLIST_KEY)).willReturn(Mono.just(false));

        // when & then
        assertThatCode(() -> validator.checkBlacklist("token").block()).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("블랙리스트에 있으면 BLACKLISTED_TOKEN")
    void rejectsBlacklisted() {
        // given
        given(redisTemplate.hasKey(BLACKLIST_KEY)).willReturn(Mono.just(true));

        // when & then
        assertThatThrownBy(() -> validator.checkBlacklist("token").block())
                .isInstanceOfSatisfying(ApiGatewayNoStackException.class, e -> assertThat(e.getCode())
                        .isEqualTo(ApiGatewayErrorCode.BLACKLISTED_TOKEN));
    }

    @Test
    @DisplayName("Redis 연결 실패 시 통과시키지 않고 AUTH_STORE_UNAVAILABLE(503)")
    void failsClosedOnConnectionFailure() {
        // given
        given(redisTemplate.hasKey(BLACKLIST_KEY))
                .willReturn(Mono.error(new RedisConnectionFailureException("connection refused")));

        // when & then
        assertAuthStoreUnavailable();
    }

    @Test
    @DisplayName("Redis 명령 타임아웃 시 통과시키지 않고 AUTH_STORE_UNAVAILABLE(503)")
    void failsClosedOnTimeout() {
        // given
        given(redisTemplate.hasKey(BLACKLIST_KEY)).willReturn(Mono.error(new QueryTimeoutException("timeout")));

        // when & then
        assertAuthStoreUnavailable();
    }

    private void assertAuthStoreUnavailable() {
        assertThatThrownBy(() -> validator.checkBlacklist("token").block())
                .isInstanceOfSatisfying(ApiGatewayException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(ApiGatewayErrorCode.AUTH_STORE_UNAVAILABLE);
                    assertThat(e.getCode().getStatus()).isEqualTo(503);
                });
    }
}
