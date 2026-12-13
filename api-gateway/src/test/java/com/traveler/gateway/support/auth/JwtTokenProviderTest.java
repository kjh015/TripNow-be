package com.traveler.gateway.support.auth;

import static com.traveler.gateway.testsupport.TestJwks.jwkSet;
import static com.traveler.gateway.testsupport.TestJwks.publicJwk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.traveler.gateway.exception.ApiGatewayNoStackException;
import com.traveler.gateway.exception.code.ApiGatewayErrorCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Jwks;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class JwtTokenProviderTest {

    private static final KeyPair OLD_KEY = Jwts.SIG.ES256.keyPair().build();
    private static final KeyPair NEW_KEY = Jwts.SIG.ES256.keyPair().build();
    private static final KeyPair UNTRUSTED_KEY = Jwts.SIG.ES256.keyPair().build();

    private static final String JWK_SET = jwkSet(publicJwk(OLD_KEY, "v1"), publicJwk(NEW_KEY, "v2"));

    @Test
    @DisplayName("JWK Set의 두 키로 각각 서명한 토큰이 모두 검증된다")
    void verifiesTokensSignedByEachKeyInSet() {
        // given
        JwtTokenProvider provider = new JwtTokenProvider(JWK_SET);

        // when
        Claims oldClaims = provider.validateToken(token(OLD_KEY, "v1")).block();
        Claims newClaims = provider.validateToken(token(NEW_KEY, "v2")).block();

        // then
        assertThat(oldClaims.getSubject()).isEqualTo("42");
        assertThat(newClaims.getSubject()).isEqualTo("42");
    }

    @Test
    @DisplayName("Set에 없는 kid는 SIGNATURE_INVALID_JWT로 검증에 실패한다")
    void rejectsUnknownKid() {
        // given
        JwtTokenProvider provider = new JwtTokenProvider(JWK_SET);

        // when & then
        assertSignatureInvalid(provider, token(UNTRUSTED_KEY, "v3"));
    }

    @Test
    @DisplayName("예상한 JWT 예외(서명 오류 등)는 에러 코드로만 처리하고 따로 WARN을 남기지 않는다")
    void expectedJwtErrorIsNotLogged(CapturedOutput output) {
        // given
        JwtTokenProvider provider = new JwtTokenProvider(JWK_SET);

        // when & then
        assertSignatureInvalid(provider, token(UNTRUSTED_KEY, "v3"));
        assertThat(output).doesNotContain("Unexpected JWT validation error");
    }

    @Test
    @DisplayName("예상하지 못한 예외는 INVALID_TOKEN_TYPE으로 응답하고 원래 예외를 WARN으로 남긴다")
    void unexpectedErrorIsLoggedWithCause(CapturedOutput output) {
        // given
        JwtTokenProvider provider = new JwtTokenProvider(JWK_SET);

        // when & then
        // "Bearer " 뒤가 비어 있으면 파서가 IllegalArgumentException을 던진다
        assertThatThrownBy(() -> provider.validateToken("").block())
                .isInstanceOfSatisfying(ApiGatewayNoStackException.class, e -> assertThat(e.getCode())
                        .isEqualTo(ApiGatewayErrorCode.INVALID_TOKEN_TYPE));
        assertThat(output)
                .contains("WARN")
                .contains("Unexpected JWT validation error")
                .contains("java.lang.IllegalArgumentException");
    }

    @Test
    @DisplayName("kid가 없는 토큰은 검증에 실패한다")
    void rejectsMissingKid() {
        // given
        JwtTokenProvider provider = new JwtTokenProvider(JWK_SET);

        // when & then
        assertSignatureInvalid(provider, token(OLD_KEY, null));
    }

    @Test
    @DisplayName("kid는 맞지만 다른 키로 서명한 토큰은 검증에 실패한다")
    void rejectsKidSignedByAnotherKey() {
        // given
        JwtTokenProvider provider = new JwtTokenProvider(JWK_SET);

        // when & then
        assertSignatureInvalid(provider, token(NEW_KEY, "v1"));
    }

    @Test
    @DisplayName("공개 JWK 설정이 없으면 기동에 실패한다")
    void requiresPublicKeyConfig() {
        // when & then
        assertThatThrownBy(() -> new JwtTokenProvider("")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("kid가 없는 공개 JWK는 기동에 실패한다")
    void requiresKidOnEveryKey() {
        // given
        String withoutKid =
                Jwks.json(Jwks.builder().key((ECPublicKey) OLD_KEY.getPublic()).build());

        // when & then
        assertThatThrownBy(() -> new JwtTokenProvider(jwkSet(withoutKid))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("kid가 중복되면 기동에 실패한다")
    void rejectsDuplicateKid() {
        // given
        String duplicated = jwkSet(publicJwk(OLD_KEY, "v1"), publicJwk(NEW_KEY, "v1"));

        // when & then
        assertThatThrownBy(() -> new JwtTokenProvider(duplicated)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("개인키가 포함된 JWK Set은 기동에 실패한다")
    void rejectsPrivateJwk() {
        // given
        String privateJwk = Jwks.UNSAFE_JSON(Jwks.builder()
                .key((ECPrivateKey) OLD_KEY.getPrivate())
                .publicKey((ECPublicKey) OLD_KEY.getPublic())
                .id("v1")
                .build());

        // when & then
        assertThatThrownBy(() -> new JwtTokenProvider(jwkSet(privateJwk))).isInstanceOf(IllegalStateException.class);
    }

    private static void assertSignatureInvalid(JwtTokenProvider provider, String token) {
        assertThatThrownBy(() -> provider.validateToken(token).block())
                .isInstanceOfSatisfying(ApiGatewayNoStackException.class, e -> assertThat(e.getCode())
                        .isEqualTo(ApiGatewayErrorCode.SIGNATURE_INVALID_JWT));
    }

    private static String token(KeyPair keyPair, String kid) {
        Instant now = Instant.now();
        JwtBuilder builder = Jwts.builder()
                .subject("42")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(600)))
                .signWith(keyPair.getPrivate(), Jwts.SIG.ES256);
        if (kid != null) {
            builder.header().keyId(kid);
        }
        return builder.compact();
    }
}
