package com.salect.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.support.FakeKakao;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 테스트에서 만든 키로 서명한 ID 토큰과 로컬 JWKS로, 조건이 하나라도 어긋나면 거부하는지 확인한다. */
class KakaoIdTokenVerifierTest {

    private static final String USER_ID = "1234567890";
    private static final String NONCE = "nonce-value";

    private final FakeKakao kakao = new FakeKakao();
    private final KakaoIdTokenVerifier verifier = verifierFor(FakeKakao.APP_KEY);

    @AfterEach
    void tearDown() {
        kakao.close();
    }

    @Test
    @DisplayName("우리 앱에 발급된 정상 토큰이면 카카오 사용자 번호를 돌려준다")
    void verify_validToken_returnsUserId() {
        assertThat(verifier.verify(kakao.idToken(USER_ID, NONCE), NONCE)).isEqualTo(USER_ID);
    }

    @Test
    @DisplayName("같은 key id를 쓴 다른 키의 서명은 거부한다")
    void verify_signedByOtherKey_isRejected() {
        String token =
                FakeKakao.sign(
                        FakeKakao.claims(USER_ID, NONCE).build(),
                        FakeKakao.newKey(kakao.key().getKeyID()));
        assertRejected(token);
    }

    @Test
    @DisplayName("카카오 공개 키 목록에 없는 key id는 거부한다")
    void verify_unknownKeyId_isRejected() {
        assertRejected(unknownKeyToken());
    }

    @Test
    @DisplayName("서명이 없는(alg none) 토큰은 거부한다")
    void verify_unsignedToken_isRejected() {
        assertRejected(new PlainJWT(FakeKakao.claims(USER_ID, NONCE).build()).serialize());
    }

    @Test
    @DisplayName("공개 키를 비밀 키처럼 써서 HS256으로 서명한 토큰은 거부한다")
    void verify_hmacSignedWithPublicKey_isRejected() throws JOSEException {
        SignedJWT jwt =
                new SignedJWT(
                        new JWSHeader.Builder(JWSAlgorithm.HS256)
                                .keyID(kakao.key().getKeyID())
                                .build(),
                        FakeKakao.claims(USER_ID, NONCE).build());
        jwt.sign(new MACSigner(kakao.key().toRSAPublicKey().getEncoded()));
        assertRejected(jwt.serialize());
    }

    @Test
    @DisplayName("발급자가 카카오가 아니면 거부한다")
    void verify_otherIssuer_isRejected() {
        assertRejected(
                kakao.sign(
                        FakeKakao.claims(USER_ID, NONCE).issuer("https://evil.example").build()));
    }

    @Test
    @DisplayName("다른 앱에 발급된 토큰은 거부한다")
    void verify_otherAudience_isRejected() {
        assertRejected(kakao.sign(FakeKakao.claims(USER_ID, NONCE).audience("other-app").build()));
    }

    @Test
    @DisplayName("만료된 토큰은 거부한다")
    void verify_expiredToken_isRejected() {
        Date past = Date.from(Instant.now().minus(Duration.ofMinutes(5)));
        assertRejected(kakao.sign(FakeKakao.claims(USER_ID, NONCE).expirationTime(past).build()));
    }

    @Test
    @DisplayName("만료 시각이 없는 토큰은 거부한다")
    void verify_withoutExpiry_isRejected() {
        assertRejected(kakao.sign(FakeKakao.claims(USER_ID, NONCE).expirationTime(null).build()));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"other-nonce", ""})
    @DisplayName("nonce가 없거나 다르면 거부한다")
    void verify_otherNonce_isRejected(String tokenNonce) {
        assertRejected(kakao.sign(FakeKakao.claims(USER_ID, tokenNonce).build()));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    @DisplayName("사용자 번호가 비어 있는 토큰은 거부한다")
    void verify_withoutSubject_isRejected(String subject) {
        assertRejected(kakao.sign(FakeKakao.claims(subject, NONCE).build()));
    }

    @Test
    @DisplayName("JWT가 아닌 문자열은 거부한다")
    void verify_garbage_isRejected() {
        assertRejected("not-a-jwt");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    @DisplayName("앱 키가 설정되지 않았으면 대상 앱이 비어 있는 토큰까지 모두 거부한다")
    void verify_appKeyNotConfigured_rejectsEveryToken(String appKey) {
        KakaoIdTokenVerifier unconfigured = verifierFor(appKey);

        assertErrorCode(
                unconfigured, kakao.idToken(USER_ID, NONCE), ErrorCode.INVALID_SOCIAL_TOKEN);
        String blankAudience =
                kakao.sign(FakeKakao.claims(USER_ID, NONCE).audience(List.of("", " ")).build());
        assertErrorCode(unconfigured, blankAudience, ErrorCode.INVALID_SOCIAL_TOKEN);
        String noAudience =
                kakao.sign(FakeKakao.claims(USER_ID, NONCE).audience((String) null).build());
        assertErrorCode(unconfigured, noAudience, ErrorCode.INVALID_SOCIAL_TOKEN);
    }

    @Test
    @DisplayName("공개 키 서버가 오류를 주면 토큰 오류가 아니라 A007이다")
    void verify_keyServerError_isUnavailable() {
        kakao.respondWith(500);
        assertErrorCode(verifier, kakao.idToken(USER_ID, NONCE), ErrorCode.SOCIAL_KEY_UNAVAILABLE);
    }

    @Test
    @Timeout(8)
    @DisplayName("공개 키 서버가 응답하지 않으면 오래 기다리지 않고 A007이다")
    void verify_keyServerHangs_timesOut() {
        kakao.delayResponse(10_000);
        assertErrorCode(verifier, kakao.idToken(USER_ID, NONCE), ErrorCode.SOCIAL_KEY_UNAVAILABLE);
    }

    @Test
    @DisplayName("공개 키는 로그인할 때마다 가져오지 않고 재사용한다")
    void verify_repeatedly_reusesKeys() {
        for (int i = 0; i < 3; i++) {
            assertThat(verifier.verify(kakao.idToken(USER_ID, NONCE), NONCE)).isEqualTo(USER_ID);
        }
        assertThat(kakao.requestCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("공개 키를 가지고 있으면 모르는 key id를 반복해서 보내도 계속 거부하고, 카카오를 매번 호출하지 않는다")
    void verify_unknownKeyIdRepeatedly_isRejectedWithoutRefetching() {
        verifier.verify(kakao.idToken(USER_ID, NONCE), NONCE);

        for (int i = 0; i < 5; i++) {
            assertRejected(unknownKeyToken());
        }
        assertThat(kakao.requestCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("공개 키를 가지고 있으면 카카오가 장애여도 모르는 key id는 거부한다")
    void verify_unknownKeyIdDuringOutageWithKeys_isRejected() {
        verifier.verify(kakao.idToken(USER_ID, NONCE), NONCE);
        kakao.respondWith(500);

        for (int i = 0; i < 5; i++) {
            assertRejected(unknownKeyToken());
        }
    }

    @Test
    @DisplayName("공개 키를 한 번도 못 가져왔으면 몇 번을 반복해도 A007이다")
    void verify_outageWithoutKeysRepeatedly_isUnavailable() {
        kakao.respondWith(500);

        for (int i = 0; i < 5; i++) {
            assertErrorCode(verifier, unknownKeyToken(), ErrorCode.SOCIAL_KEY_UNAVAILABLE);
        }
    }

    @Test
    @DisplayName("카카오가 키를 교체하면 새 키로 서명한 토큰을 받아들인다")
    void verify_afterKeyRotation_acceptsNewKey() {
        verifier.verify(kakao.idToken(USER_ID, NONCE), NONCE);
        kakao.rotateKey();

        assertThat(verifier.verify(kakao.idToken(USER_ID, NONCE), NONCE)).isEqualTo(USER_ID);
    }

    private static String unknownKeyToken() {
        return FakeKakao.sign(
                FakeKakao.claims(USER_ID, NONCE).build(), FakeKakao.newKey("unknown"));
    }

    private KakaoIdTokenVerifier verifierFor(String appKey) {
        return new KakaoIdTokenVerifier(
                new KakaoProperties(appKey, FakeKakao.ISSUER, kakao.jwkSetUri()));
    }

    private void assertRejected(String token) {
        assertErrorCode(verifier, token, ErrorCode.INVALID_SOCIAL_TOKEN);
    }

    private static void assertErrorCode(
            KakaoIdTokenVerifier target, String token, ErrorCode expected) {
        assertThatThrownBy(() -> target.verify(token, NONCE))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
