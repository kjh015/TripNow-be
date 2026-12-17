package com.traveler.member.domain.auth.support;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.traveler.member.domain.auth.repository.RefreshTokenRepository;
import com.traveler.member.domain.auth.repository.TokenBlacklistRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;

@ExtendWith(MockitoExtension.class)
class AuthTokenRevokerTest {

    private static final Long MEMBER_ID = 7L;
    private static final String ACCESS_TOKEN = "access-token";

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private TokenBlacklistRepository tokenBlacklistRepository;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @InjectMocks
    private AuthTokenRevoker authTokenRevoker;

    @Test
    @DisplayName("revokeAll은 Redis 예외를 그대로 전파한다 (로그아웃 실패를 알린다)")
    void revokeAllPropagatesWhenRedisFails() {
        // given
        willThrow(new RedisConnectionFailureException("down"))
                .given(refreshTokenRepository)
                .deleteByMemberId(MEMBER_ID);

        // when & then
        assertThatThrownBy(() -> authTokenRevoker.revokeAll(MEMBER_ID, ACCESS_TOKEN))
                .isInstanceOf(RedisConnectionFailureException.class);
    }

    @Test
    @DisplayName("블랙리스트 등록을 리프레시 토큰 삭제보다 먼저 한다")
    void revokeAllBlacklistsBeforeDeletingRefreshToken() {
        // given
        given(jwtTokenProvider.getRemainingExpirationTime(ACCESS_TOKEN)).willReturn(1_000L);

        // when
        authTokenRevoker.revokeAll(MEMBER_ID, ACCESS_TOKEN);

        // then
        InOrder inOrder = inOrder(tokenBlacklistRepository, refreshTokenRepository);
        inOrder.verify(tokenBlacklistRepository).save(anyString(), eq(1_000L));
        inOrder.verify(refreshTokenRepository).deleteByMemberId(MEMBER_ID);
    }

    @Test
    @DisplayName("리프레시 토큰 삭제가 실패해도 블랙리스트 등록은 한다")
    void revokeAllStillBlacklistsWhenRefreshDeleteFails() {
        // given
        given(jwtTokenProvider.getRemainingExpirationTime(ACCESS_TOKEN)).willReturn(1_000L);
        willThrow(new QueryTimeoutException("timeout"))
                .given(refreshTokenRepository)
                .deleteByMemberId(MEMBER_ID);

        // when & then
        assertThatThrownBy(() -> authTokenRevoker.revokeAll(MEMBER_ID, ACCESS_TOKEN))
                .isInstanceOf(QueryTimeoutException.class);
        verify(tokenBlacklistRepository).save(anyString(), eq(1_000L));
    }

    @Test
    @DisplayName("이미 만료된 액세스 토큰은 블랙리스트에 등록하지 않는다")
    void revokeAllSkipsBlacklistWhenAccessTokenExpired() {
        // given
        given(jwtTokenProvider.getRemainingExpirationTime(ACCESS_TOKEN)).willReturn(0L);

        // when
        authTokenRevoker.revokeAll(MEMBER_ID, ACCESS_TOKEN);

        // then
        verify(refreshTokenRepository).deleteByMemberId(MEMBER_ID);
        verify(tokenBlacklistRepository, never()).save(anyString(), anyLong());
    }
}
