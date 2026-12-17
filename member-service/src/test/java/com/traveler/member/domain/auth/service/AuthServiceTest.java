package com.traveler.member.domain.auth.service;

import static com.traveler.member.testsupport.fixture.MemberFixture.KAKAO_PROVIDER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.traveler.common.core.auth.AuthConstants;
import com.traveler.common.core.code.ErrorCode;
import com.traveler.member.domain.auth.dto.AuthTokens;
import com.traveler.member.domain.auth.dto.request.AuthRequest;
import com.traveler.member.domain.auth.dto.response.AuthResponse;
import com.traveler.member.domain.auth.mapper.AuthMapper;
import com.traveler.member.domain.auth.repository.RefreshTokenRepository;
import com.traveler.member.domain.auth.support.AuthTokenRevoker;
import com.traveler.member.domain.auth.support.JwtTokenProvider;
import com.traveler.member.domain.auth.support.SocialMemberRegistrar;
import com.traveler.member.domain.member.entity.Member;
import com.traveler.member.domain.member.enums.Provider;
import com.traveler.member.domain.member.repository.MemberRepository;
import com.traveler.member.global.exception.MemberServiceException;
import com.traveler.member.global.exception.code.MemberServiceErrorCode;
import com.traveler.member.global.util.TokenHashUtil;
import com.traveler.member.testsupport.fixture.MemberFixture;
import io.jsonwebtoken.Claims;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(OutputCaptureExtension.class)
class AuthServiceTest {

    private static final Long EXISTING_MEMBER_ID = 7L;
    private static final String REFRESH_TOKEN = "stored-refresh-token";

    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final RefreshTokenRepository refreshTokenRepository = mock(RefreshTokenRepository.class);
    private final AuthTokenRevoker authTokenRevoker = mock(AuthTokenRevoker.class);
    private final AuthMapper authMapper = mock(AuthMapper.class);
    private final JwtTokenProvider jwtTokenProvider = mock(JwtTokenProvider.class);
    private final SocialMemberRegistrar socialMemberRegistrar = mock(SocialMemberRegistrar.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);

    private final AuthService authService = new AuthService(
            memberRepository,
            refreshTokenRepository,
            authTokenRevoker,
            authMapper,
            jwtTokenProvider,
            socialMemberRegistrar,
            passwordEncoder);

    private final AuthRequest.OAuthLoginDTO dto =
            new AuthRequest.OAuthLoginDTO(Provider.KAKAO, KAKAO_PROVIDER_ID, "traveler@example.com");

    @BeforeEach
    void setUp() {
        given(jwtTokenProvider.createAccessToken(anyLong(), any())).willReturn("access-token");
        given(jwtTokenProvider.createRefreshToken(anyLong(), any())).willReturn("refresh-token");
        given(authMapper.toLoginResultDTO(any(), any())).willAnswer(invocation -> {
            AuthTokens tokens = invocation.getArgument(0);
            Member member = invocation.getArgument(1);
            return new AuthResponse.LoginResult(
                    tokens, new AuthResponse.LoginDTO(member.getId(), member.getNickname()));
        });
    }

    @Test
    @DisplayName("동시 최초 로그인으로 저장이 중복 키로 실패하면 재조회한 회원으로 토큰을 발급한다")
    void loginOrSignupReloadsMemberAndIssuesTokensWhenDuplicateKey() {
        // given
        Member existing = MemberFixture.kakaoMember(EXISTING_MEMBER_ID);
        given(memberRepository.findByProviderAndProviderIdAndIsDeletedFalse(Provider.KAKAO, KAKAO_PROVIDER_ID))
                .willReturn(Optional.empty())
                .willReturn(Optional.of(existing));
        given(socialMemberRegistrar.register(dto)).willThrow(integrityViolation(1062, "23000"));

        // when
        AuthResponse.LoginResult result = authService.loginOrSignup(dto);

        // then
        assertThat(result.loginInfo().memberId()).isEqualTo(EXISTING_MEMBER_ID);
        assertThat(result.tokens().accessToken()).isEqualTo("access-token");
        assertThat(result.tokens().refreshToken()).isEqualTo("refresh-token");
        verify(refreshTokenRepository).save(eq(EXISTING_MEMBER_ID), anyString(), anyLong());
    }

    @Test
    @DisplayName("중복 키가 아닌 무결성 위반은 재조회하지 않고 DATABASE_ERROR로 변환한다")
    void loginOrSignupThrowsDatabaseErrorWhenOtherIntegrityViolation() {
        // given
        given(memberRepository.findByProviderAndProviderIdAndIsDeletedFalse(Provider.KAKAO, KAKAO_PROVIDER_ID))
                .willReturn(Optional.empty());
        // MySQL 1048: Column cannot be null
        given(socialMemberRegistrar.register(dto)).willThrow(integrityViolation(1048, "23000"));

        // when & then
        assertThatThrownBy(() -> authService.loginOrSignup(dto))
                .isInstanceOfSatisfying(MemberServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(ErrorCode.DATABASE_ERROR));
        verify(refreshTokenRepository, never()).save(anyLong(), anyString(), anyLong());
    }

    @Test
    @DisplayName("기존 회원이 없으면 새로 가입한 회원으로 토큰을 발급한다")
    void loginOrSignupRegistersAndIssuesTokensWhenNewMember() {
        // given
        Member created = MemberFixture.kakaoMember(8L);
        given(memberRepository.findByProviderAndProviderIdAndIsDeletedFalse(Provider.KAKAO, KAKAO_PROVIDER_ID))
                .willReturn(Optional.empty());
        given(socialMemberRegistrar.register(dto)).willReturn(created);

        // when
        AuthResponse.LoginResult result = authService.loginOrSignup(dto);

        // then
        assertThat(result.loginInfo().memberId()).isEqualTo(8L);
        verify(refreshTokenRepository).save(eq(8L), anyString(), anyLong());
    }

    @Test
    @DisplayName("탈퇴한 회원의 리프레시 토큰으로 재발급하면 저장된 리프레시 토큰을 지우고 TOKEN_REISSUE_FAILED로 실패한다")
    void reissueDeletesRefreshTokenAndThrowsWhenWithdrawnMember() {
        // given
        givenValidRefreshToken(EXISTING_MEMBER_ID);
        given(memberRepository.findActiveByIdWithRoles(EXISTING_MEMBER_ID)).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> authService.reissue(REFRESH_TOKEN))
                .isInstanceOfSatisfying(MemberServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(MemberServiceErrorCode.TOKEN_REISSUE_FAILED));
        verify(refreshTokenRepository).deleteByMemberId(EXISTING_MEMBER_ID);
        verify(refreshTokenRepository, never()).save(anyLong(), anyString(), anyLong());
    }

    @Test
    @DisplayName("활성 회원의 리프레시 토큰으로 재발급하면 새 토큰을 발급하고 저장한다")
    void reissueRotatesTokensWhenActiveMember() {
        // given
        givenValidRefreshToken(EXISTING_MEMBER_ID);
        given(memberRepository.findActiveByIdWithRoles(EXISTING_MEMBER_ID))
                .willReturn(Optional.of(MemberFixture.kakaoMember(EXISTING_MEMBER_ID)));
        given(refreshTokenRepository.findByMemberId(EXISTING_MEMBER_ID))
                .willReturn(Optional.of(TokenHashUtil.hash(REFRESH_TOKEN)));

        // when
        AuthResponse.LoginResult result = authService.reissue(REFRESH_TOKEN);

        // then
        assertThat(result.tokens().refreshToken()).isEqualTo("refresh-token");
        verify(refreshTokenRepository).save(eq(EXISTING_MEMBER_ID), anyString(), anyLong());
        verify(refreshTokenRepository, never()).deleteByMemberId(anyLong());
    }

    @Test
    @DisplayName("저장된 토큰과 다른 리프레시 토큰으로 재발급하면 재사용 의심 WARN을 남기고 저장된 토큰을 지운 뒤 REFRESH_TOKEN_NOT_FOUND로 실패한다")
    void reissueWarnsAndDeletesStoredTokenWhenRefreshTokenReused(CapturedOutput output) {
        // given
        givenValidRefreshToken(EXISTING_MEMBER_ID);
        given(memberRepository.findActiveByIdWithRoles(EXISTING_MEMBER_ID))
                .willReturn(Optional.of(MemberFixture.kakaoMember(EXISTING_MEMBER_ID)));
        given(refreshTokenRepository.findByMemberId(EXISTING_MEMBER_ID))
                .willReturn(Optional.of(TokenHashUtil.hash("rotated-newer-refresh-token")));

        // when & then
        assertThatThrownBy(() -> authService.reissue(REFRESH_TOKEN))
                .isInstanceOfSatisfying(MemberServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(MemberServiceErrorCode.REFRESH_TOKEN_NOT_FOUND));
        verify(refreshTokenRepository).deleteByMemberId(EXISTING_MEMBER_ID);
        assertThat(output)
                .contains("WARN")
                .contains("리프레시 토큰 재사용 의심")
                .contains("memberId=" + EXISTING_MEMBER_ID)
                .doesNotContain(REFRESH_TOKEN);
    }

    @Test
    @DisplayName("저장된 리프레시 토큰이 없으면 401 REFRESH_TOKEN_NOT_FOUND이고, 재사용 의심과 구분되는 WARN을 남긴다")
    void reissueWarnsDistinctMessageWhenNoStoredRefreshToken(CapturedOutput output) {
        // given
        givenValidRefreshToken(EXISTING_MEMBER_ID);
        given(memberRepository.findActiveByIdWithRoles(EXISTING_MEMBER_ID))
                .willReturn(Optional.of(MemberFixture.kakaoMember(EXISTING_MEMBER_ID)));
        given(refreshTokenRepository.findByMemberId(EXISTING_MEMBER_ID)).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> authService.reissue(REFRESH_TOKEN))
                .isInstanceOfSatisfying(MemberServiceException.class, e -> assertThat(e.getCode())
                        .isEqualTo(MemberServiceErrorCode.REFRESH_TOKEN_NOT_FOUND));
        assertThat(output).contains("저장된 리프레시 토큰 없음").doesNotContain("재사용 의심");
    }

    @Test
    @DisplayName("로그아웃은 리프레시 토큰 삭제와 액세스 토큰 블랙리스트 등록을 위임한다")
    void logoutRevokesTokens() {
        // when
        authService.logout(EXISTING_MEMBER_ID, "access-token");

        // then
        verify(authTokenRevoker).revokeAll(EXISTING_MEMBER_ID, "access-token");
    }

    private void givenValidRefreshToken(Long memberId) {
        Claims claims = mock(Claims.class);
        given(jwtTokenProvider.validateToken(REFRESH_TOKEN)).willReturn(claims);
        given(jwtTokenProvider.getTokenType(claims)).willReturn(AuthConstants.TOKEN_TYPE_REFRESH);
        given(jwtTokenProvider.getUserId(claims)).willReturn(memberId);
    }

    private DataIntegrityViolationException integrityViolation(int vendorCode, String sqlState) {
        SQLException cause = new SQLIntegrityConstraintViolationException("constraint violation", sqlState, vendorCode);
        return new DataIntegrityViolationException("could not execute statement", cause);
    }
}
