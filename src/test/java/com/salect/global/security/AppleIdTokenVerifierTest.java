package com.salect.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jwt.SignedJWT;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.support.FakeApple;
import com.salect.support.FakeKakao;
import java.security.interfaces.ECPrivateKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** 테스트에서 만든 키로 서명한 애플 ID 토큰과 로컬 JWKS로, 조건이 하나라도 어긋나면 거부하는지 확인한다. */
@ExtendWith(OutputCaptureExtension.class)
class AppleIdTokenVerifierTest {

    private static final String USER_ID = "001234.abcdef0123456789.0123";
    private static final String NONCE = "nonce-value";

    private final FakeApple apple = new FakeApple();
    private final AppleIdTokenVerifier verifier = verifierFor(FakeApple.BUNDLE_ID);

    @AfterEach
    void tearDown() {
        apple.close();
    }

    @Test
    @DisplayName("우리 앱에 발급된 정상 토큰이면 애플 사용자 식별자를 돌려준다")
    void verify_validToken_returnsUserId() {
        assertThat(verifier.verify(apple.idToken(USER_ID, NONCE), NONCE)).isEqualTo(USER_ID);
    }

    @Test
    @DisplayName("같은 key id를 쓴 다른 키의 서명은 거부한다")
    void verify_signedByOtherKey_isRejected() {
        assertRejected(
                FakeKakao.sign(
                        FakeApple.claims(USER_ID, NONCE).build(),
                        FakeKakao.newKey(apple.key().getKeyID())));
    }

    @Test
    @DisplayName("ES256으로 서명한 토큰은 거부한다")
    void verify_es256_isRejected() throws JOSEException {
        SignedJWT jwt =
                new SignedJWT(
                        new JWSHeader.Builder(JWSAlgorithm.ES256)
                                .keyID(apple.key().getKeyID())
                                .build(),
                        FakeApple.claims(USER_ID, NONCE).build());
        jwt.sign(new ECDSASigner((ECPrivateKey) FakeApple.newEcKey("secp256r1").getPrivate()));
        assertRejected(jwt.serialize());
    }

    @Test
    @DisplayName("발급자가 애플이 아니면 거부한다")
    void verify_otherIssuer_isRejected() {
        assertRejected(
                apple.sign(FakeApple.claims(USER_ID, NONCE).issuer(FakeKakao.ISSUER).build()));
    }

    @Test
    @DisplayName("다른 앱에 발급된 토큰은 거부한다")
    void verify_otherAudience_isRejected() {
        assertRejected(apple.sign(FakeApple.claims(USER_ID, NONCE).audience("other").build()));
    }

    @Test
    @DisplayName("만료된 토큰은 거부한다")
    void verify_expiredToken_isRejected() {
        Date past = Date.from(Instant.now().minus(Duration.ofMinutes(5)));
        assertRejected(apple.sign(FakeApple.claims(USER_ID, NONCE).expirationTime(past).build()));
    }

    @Test
    @DisplayName("만료 시각이 없는 토큰은 거부한다")
    void verify_withoutExpiry_isRejected() {
        assertRejected(apple.sign(FakeApple.claims(USER_ID, NONCE).expirationTime(null).build()));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"other-nonce", ""})
    @DisplayName("nonce가 없거나 다르면 거부한다")
    void verify_otherNonce_isRejected(String tokenNonce) {
        assertRejected(apple.sign(FakeApple.claims(USER_ID, tokenNonce).build()));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    @DisplayName("사용자 식별자가 비어 있는 토큰은 거부한다")
    void verify_withoutSubject_isRejected(String subject) {
        assertRejected(apple.sign(FakeApple.claims(subject, NONCE).build()));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    @DisplayName("Bundle ID가 설정되지 않았으면 모두 거부한다")
    void verify_bundleIdNotConfigured_rejectsEveryToken(String bundleId) {
        assertErrorCode(
                verifierFor(bundleId),
                apple.idToken(USER_ID, NONCE),
                ErrorCode.INVALID_SOCIAL_TOKEN);
    }

    @Test
    @DisplayName("공개 키 서버가 오류를 주면 토큰 오류가 아니라 A007이고, 로그에 애플이라고 남긴다")
    void verify_keyServerError_isUnavailable(CapturedOutput output) {
        apple.respondKeysWith(500);

        assertErrorCode(verifier, apple.idToken(USER_ID, NONCE), ErrorCode.SOCIAL_KEY_UNAVAILABLE);
        assertThat(output.getAll()).contains("애플 공개 키 조회 실패").doesNotContain("카카오");
    }

    private AppleIdTokenVerifier verifierFor(String bundleId) {
        return new AppleIdTokenVerifier(
                new AppleProperties(bundleId, FakeApple.ISSUER, apple.jwkSetUri()));
    }

    private void assertRejected(String token) {
        assertErrorCode(verifier, token, ErrorCode.INVALID_SOCIAL_TOKEN);
    }

    private static void assertErrorCode(
            AppleIdTokenVerifier target, String token, ErrorCode expected) {
        assertThatThrownBy(() -> target.verify(token, NONCE))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
