package com.salect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

import com.salect.auth.domain.SocialProvider;
import com.salect.auth.dto.LoginStatus;
import com.salect.auth.dto.SignupRequest;
import com.salect.auth.dto.SocialLoginRequest;
import com.salect.auth.dto.SocialLoginResponse;
import com.salect.auth.dto.TokenResponse;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.JwtConfig;
import com.salect.global.security.SocialIdTokenVerifier;
import com.salect.support.Concurrently;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.terms.domain.TermsType;
import com.salect.terms.dto.TermsAgreementRequest;
import com.salect.terms.service.TermsService;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 소셜 로그인부터 가입까지를 실제 PostgreSQL에서 확인한다. 외부 호출인 ID 토큰 검증만 대신한다. */
@ServiceDbTest
@Import({
    SocialLoginService.class,
    SignupService.class,
    TokenService.class,
    AccessTokenIssuer.class,
    TermsService.class,
    JwtConfig.class
})
@ExtendWith(OutputCaptureExtension.class)
class SocialSignupTest {

    private static final String KAKAO_USER_ID = "9876543210";
    private static final List<TermsAgreementRequest> REQUIRED_AGREED =
            List.of(
                    new TermsAgreementRequest(TermsType.SERVICE, "1"),
                    new TermsAgreementRequest(TermsType.AGE_OVER_14, "1"));

    @Autowired private SocialLoginService socialLoginService;
    @Autowired private SignupService signupService;
    @Autowired private JwtDecoder jwtDecoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MutableClock clock;
    @MockitoBean private SocialIdTokenVerifier idTokenVerifier;

    @BeforeEach
    void setUp() {
        given(idTokenVerifier.verify("id-token", "nonce")).willReturn(KAKAO_USER_ID);
    }

    @Test
    @DisplayName("처음 온 사용자는 회원을 만들지 않고 30분짜리 signupToken을 받는다")
    void login_newUser_returnsSignupToken() {
        SocialLoginResponse response = login();

        assertThat(response.status()).isEqualTo(LoginStatus.SIGNUP_REQUIRED);
        assertThat(response.signupToken()).matches("[A-Za-z0-9_-]{43}");
        assertThat(response.tokens()).isNull();
        assertThat(count("users")).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "select token_hash = encode(sha256(convert_to(?, 'UTF8')), 'hex')"
                                        + " and expires_at = created_at + interval '30 minutes'"
                                        + " from signup_tickets",
                                Boolean.class,
                                response.signupToken()))
                .isTrue();
    }

    @Test
    @DisplayName("ID 토큰은 DB 트랜잭션 밖에서 검증한다")
    void login_verifiesOutsideTransaction() {
        AtomicBoolean inTransaction = new AtomicBoolean(true);
        given(idTokenVerifier.verify(anyString(), anyString()))
                .willAnswer(
                        invocation -> {
                            inTransaction.set(
                                    TransactionSynchronizationManager.isActualTransactionActive());
                            return KAKAO_USER_ID;
                        });

        login();

        assertThat(inTransaction).isFalse();
    }

    @Test
    @DisplayName("약관에 동의하면 회원·계정 연결·동의 내역이 저장되고 토큰을 받는다")
    void signup_agreed_createsUser() {
        TokenResponse tokens = signup(login().signupToken());

        Long userId = jdbc.queryForObject("select id from users", Long.class);
        assertThat(jwtDecoder.decode(tokens.accessToken()).getSubject())
                .isEqualTo(userId.toString());
        assertThat(
                        jdbc.queryForObject(
                                "select user_id from social_accounts"
                                        + " where provider = 'KAKAO' and provider_user_id = ?",
                                Long.class,
                                KAKAO_USER_ID))
                .isEqualTo(userId);
        assertThat(count("terms_agreements")).isEqualTo(2);
        assertThat(count("signup_tickets")).isZero();
    }

    @Test
    @DisplayName("혜택 알림에 동의하지 않고 가입하면 동의하지 않음이고 바꾼 시각이 없다")
    void signup_withoutBenefitNotification_isNotAgreed() {
        signup(login().signupToken());

        assertThat(benefitConsents()).containsExactly("false:null");
    }

    @Test
    @DisplayName("혜택 알림에 동의하고 가입하면 동의함과 그 시각, 동의한 버전이 저장된다")
    void signup_withBenefitNotification_savesConsent() {
        signupService.signup(
                new SignupRequest(login().signupToken(), withBenefitNotification("1"), null));

        assertThat(benefitConsents()).containsExactly("true:true");
        assertThat(
                        jdbc.queryForList(
                                "select version from terms_agreements"
                                        + " where type = 'BENEFIT_NOTIFICATION'",
                                String.class))
                .containsExactly("1");
    }

    @Test
    @DisplayName("혜택 알림의 버전이 다르면 U001이고 회원이 생기지 않는다")
    void signup_otherBenefitNotificationVersion_fails() {
        String signupToken = login().signupToken();

        assertFails(
                new SignupRequest(signupToken, withBenefitNotification("0"), null),
                ErrorCode.TERMS_NOT_AGREED);

        assertThat(count("users")).isZero();
        assertThat(signup(signupToken).accessToken()).isNotNull();
    }

    @Test
    @DisplayName("가입한 사용자가 다시 로그인하면 같은 회원의 토큰을 받는다")
    void login_existingUser_returnsTokens() {
        TokenResponse signedUp = signup(login().signupToken());

        SocialLoginResponse response = login();

        assertThat(response.status()).isEqualTo(LoginStatus.LOGGED_IN);
        assertThat(response.signupToken()).isNull();
        assertThat(jwtDecoder.decode(response.tokens().accessToken()).getSubject())
                .isEqualTo(jwtDecoder.decode(signedUp.accessToken()).getSubject());
        assertThat(count("users")).isEqualTo(1);
    }

    @Test
    @DisplayName("약관 오류로 실패하면 회원이 생기지 않고 signupToken은 다시 쓸 수 있다")
    void signup_termsMissing_keepsSignupToken() {
        String signupToken = login().signupToken();

        assertFails(
                new SignupRequest(signupToken, REQUIRED_AGREED.subList(0, 1), null),
                ErrorCode.TERMS_NOT_AGREED);

        assertThat(count("users")).isZero();
        assertThat(count("social_accounts")).isZero();
        assertThat(signup(signupToken).accessToken()).isNotNull();
    }

    @Test
    @DisplayName("이미 쓴 signupToken은 A006이다")
    void signup_usedToken_fails() {
        String signupToken = login().signupToken();
        signup(signupToken);

        assertFails(signupToken, ErrorCode.INVALID_SIGNUP_TOKEN);
    }

    @Test
    @DisplayName("30분이 지난 signupToken은 A006이다")
    void signup_expiredToken_fails() {
        String signupToken = login().signupToken();
        clock.advance(Duration.ofMinutes(30));

        assertFails(signupToken, ErrorCode.INVALID_SIGNUP_TOKEN);
    }

    @Test
    @DisplayName("발급한 적 없는 signupToken은 A006이다")
    void signup_unknownToken_fails() {
        assertFails("unknown-token", ErrorCode.INVALID_SIGNUP_TOKEN);
    }

    @Test
    @DisplayName("다른 signupToken으로 이미 가입된 계정이면 U002이고, 로그에 카카오 사용자 번호가 남지 않는다")
    void signup_alreadyRegistered_failsWithoutLoggingUserId(CapturedOutput output) {
        String first = login().signupToken();
        String second = login().signupToken();
        signup(first);

        assertFails(second, ErrorCode.ALREADY_REGISTERED);

        assertThat(count("users")).isEqualTo(1);
        assertThat(output.getAll()).doesNotContain(KAKAO_USER_ID);
    }

    @RepeatedTest(10)
    @DisplayName("같은 signupToken으로 동시에 가입해도 회원은 한 명이고, 나머지 요청은 A006이다")
    void signup_sameTokenConcurrently_createsOneUser() throws Exception {
        String signupToken = login().signupToken();

        List<Object> results =
                Concurrently.run(() -> signup(signupToken), () -> signup(signupToken));

        assertOneSuccessAndOneFailure(results, ErrorCode.INVALID_SIGNUP_TOKEN);
    }

    @RepeatedTest(10)
    @DisplayName("한 계정이 서로 다른 signupToken으로 동시에 가입해도 회원은 한 명이고, 나머지 요청은 U002다")
    void signup_sameAccountConcurrently_createsOneUser() throws Exception {
        String first = login().signupToken();
        String second = login().signupToken();

        List<Object> results = Concurrently.run(() -> signup(first), () -> signup(second));

        assertOneSuccessAndOneFailure(results, ErrorCode.ALREADY_REGISTERED);
    }

    /** 회원마다 "동의했는지:바꾼 시각이 지금인지". 시각이 없으면 null이다. */
    private List<String> benefitConsents() {
        return jdbc.queryForList(
                "select is_benefit_notification_agreed || ':'"
                        + " || coalesce((benefit_notification_changed_at = ?)::text, 'null')"
                        + " from users",
                String.class,
                Timestamp.from(clock.instant()));
    }

    private static List<TermsAgreementRequest> withBenefitNotification(String version) {
        return Stream.concat(
                        REQUIRED_AGREED.stream(),
                        Stream.of(
                                new TermsAgreementRequest(TermsType.BENEFIT_NOTIFICATION, version)))
                .toList();
    }

    private void assertOneSuccessAndOneFailure(List<Object> results, ErrorCode expected) {
        assertThat(results).hasAtLeastOneElementOfType(TokenResponse.class);
        assertThat(results)
                .filteredOn(BusinessException.class::isInstance)
                .singleElement()
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(expected);
        assertThat(count("users")).isEqualTo(1);
        assertThat(count("social_accounts")).isEqualTo(1);
        assertThat(count("terms_agreements")).isEqualTo(2);
        assertThat(count("refresh_tokens")).isEqualTo(1);
    }

    private SocialLoginResponse login() {
        return socialLoginService.login(
                new SocialLoginRequest(SocialProvider.KAKAO, "id-token", "nonce"));
    }

    private TokenResponse signup(String signupToken) {
        return signupService.signup(new SignupRequest(signupToken, REQUIRED_AGREED, null));
    }

    private void assertFails(String signupToken, ErrorCode expected) {
        assertFails(new SignupRequest(signupToken, REQUIRED_AGREED, null), expected);
    }

    private void assertFails(SignupRequest request, ErrorCode expected) {
        assertThatThrownBy(() -> signupService.signup(request))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
