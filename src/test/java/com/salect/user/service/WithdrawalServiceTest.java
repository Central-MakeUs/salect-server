package com.salect.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.salect.auth.domain.SocialProvider;
import com.salect.auth.dto.LoginStatus;
import com.salect.auth.dto.SignupRequest;
import com.salect.auth.dto.SocialLoginRequest;
import com.salect.auth.dto.SocialLoginResponse;
import com.salect.auth.dto.TokenResponse;
import com.salect.auth.service.SignupService;
import com.salect.auth.service.SocialLoginService;
import com.salect.auth.service.TokenService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.JwtConfig;
import com.salect.global.security.SocialIdTokenVerifier;
import com.salect.global.security.SocialUnlinker;
import com.salect.support.ServiceDbTest;
import com.salect.terms.domain.TermsType;
import com.salect.terms.dto.TermsAgreementRequest;
import com.salect.terms.service.TermsService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** 탈퇴로 무엇이 지워지고 남는지를 실제 PostgreSQL에서 확인한다. 카카오 호출만 대신한다. */
@ServiceDbTest
@Import({WithdrawalServiceTest.Services.class, JwtConfig.class})
class WithdrawalServiceTest {

    private static final String KAKAO_USER_ID = "1001";
    private static final String OTHER_KAKAO_USER_ID = "2002";
    private static final List<String> USER_TABLES =
            List.of("users", "social_accounts", "terms_agreements", "refresh_tokens");

    @Autowired private WithdrawalService withdrawalService;
    @Autowired private SocialLoginService socialLoginService;
    @Autowired private SignupService signupService;
    @Autowired private TokenService tokenService;
    @Autowired private JwtDecoder jwtDecoder;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private SocialIdTokenVerifier idTokenVerifier;
    @MockitoBean private SocialUnlinker unlinker;

    @BeforeEach
    void setUp() {
        // ID 토큰 자리에 카카오 회원번호를 그대로 넣어 쓴다
        given(idTokenVerifier.verify(anyString(), any()))
                .willAnswer(invocation -> invocation.getArgument(0));
        given(unlinker.unlink(KAKAO_USER_ID)).willReturn(true);
    }

    @Test
    @DisplayName("탈퇴하면 회원과 연결된 행과 남은 가입 대기표가 모두 지워지고 재시도 대상은 없다")
    void withdraw_connectedUser_deletesEverything() {
        String unusedTicket = login(KAKAO_USER_ID).signupToken();
        Long userId = signUp(KAKAO_USER_ID);
        login(KAKAO_USER_ID);
        assertThat(unusedTicket).isNotNull();
        assertThat(count("signup_tickets")).isEqualTo(1);

        withdrawalService.withdraw(userId);

        assertThat(USER_TABLES).allSatisfy(table -> assertThat(count(table)).as(table).isZero());
        assertThat(count("signup_tickets")).isZero();
        assertThat(count("social_unlink_tasks")).isZero();
        then(unlinker).should().unlink(KAKAO_USER_ID);
    }

    @Test
    @DisplayName("다른 회원의 데이터와 가입 대기표는 그대로다")
    void withdraw_keepsOtherUsers() {
        login(OTHER_KAKAO_USER_ID);
        signUp(OTHER_KAKAO_USER_ID);
        Long userId = signUp(KAKAO_USER_ID);

        withdrawalService.withdraw(userId);

        assertThat(count("users")).isEqualTo(1);
        assertThat(jdbc.queryForList("select provider_user_id from social_accounts", String.class))
                .containsExactly(OTHER_KAKAO_USER_ID);
        assertThat(count("terms_agreements")).isEqualTo(3);
        assertThat(count("refresh_tokens")).isEqualTo(1);
        assertThat(count("signup_tickets")).isEqualTo(1);
    }

    @Test
    @DisplayName("카카오 연결을 끊지 못해도 회원은 지우고 재시도 대상 1건을 남긴다")
    void withdraw_unlinkFailed_savesTask() {
        Long userId = signUp(KAKAO_USER_ID);
        given(unlinker.unlink(KAKAO_USER_ID)).willReturn(false);

        withdrawalService.withdraw(userId);

        assertThat(count("users")).isZero();
        assertThat(jdbc.queryForList("select provider, provider_user_id from social_unlink_tasks"))
                .containsExactly(Map.of("provider", "KAKAO", "provider_user_id", KAKAO_USER_ID));
    }

    @Test
    @DisplayName("이미 탈퇴한 회원이면 카카오를 부르지 않고 조용히 끝난다")
    void withdraw_alreadyWithdrawn_doesNothing() {
        withdrawalService.withdraw(999L);

        then(unlinker).should(never()).unlink(any());
        assertThat(count("social_unlink_tasks")).isZero();
    }

    @Test
    @DisplayName("DB 삭제가 실패하면 전부 되돌려지고 다시 탈퇴할 수 있다")
    void withdraw_deleteFails_rollsBackAndCanRetry() {
        login(KAKAO_USER_ID);
        Long userId = signUp(KAKAO_USER_ID);
        given(unlinker.unlink(KAKAO_USER_ID)).willReturn(false);
        // 회원 행을 지우는 마지막 단계에서 외래 키 위반이 나게 한다
        jdbc.execute("create table delete_blocker (user_id bigint references users (id))");
        try {
            jdbc.update("insert into delete_blocker values (?)", userId);

            assertThatThrownBy(() -> withdrawalService.withdraw(userId))
                    .isInstanceOf(DataIntegrityViolationException.class);

            assertThat(count("users")).isEqualTo(1);
            assertThat(count("social_accounts")).isEqualTo(1);
            assertThat(count("terms_agreements")).isEqualTo(3);
            assertThat(count("refresh_tokens")).isEqualTo(1);
            assertThat(count("signup_tickets")).isEqualTo(1);
            assertThat(count("social_unlink_tasks")).isZero();
        } finally {
            jdbc.execute("drop table delete_blocker");
        }

        withdrawalService.withdraw(userId);

        assertThat(count("users")).isZero();
        assertThat(count("social_unlink_tasks")).isEqualTo(1);
    }

    @Test
    @DisplayName("탈퇴하면 이전 Refresh Token은 A004이고, 같은 계정으로 로그인하면 신규 가입 흐름이다")
    void withdraw_thenRefreshAndLogin_areTreatedAsNew() {
        Long userId = signUp(KAKAO_USER_ID);
        String refreshToken = login(KAKAO_USER_ID).tokens().refreshToken();

        withdrawalService.withdraw(userId);

        assertThatThrownBy(() -> tokenService.refresh(refreshToken))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN));
        assertThat(login(KAKAO_USER_ID).status()).isEqualTo(LoginStatus.SIGNUP_REQUIRED);
    }

    @Test
    @DisplayName("같은 계정으로 다시 가입하면 새 회원이고, 그 계정의 재시도 대상만 지워진다")
    void signup_afterWithdrawal_clearsOwnTask() {
        Long firstUserId = signUp(KAKAO_USER_ID);
        Long otherUserId = signUp(OTHER_KAKAO_USER_ID);
        given(unlinker.unlink(anyString())).willReturn(false);
        withdrawalService.withdraw(firstUserId);
        withdrawalService.withdraw(otherUserId);
        assertThat(count("social_unlink_tasks")).isEqualTo(2);

        Long secondUserId = signUp(KAKAO_USER_ID);

        assertThat(secondUserId).isNotEqualTo(firstUserId);
        assertThat(
                        jdbc.queryForList(
                                "select provider_user_id from social_unlink_tasks", String.class))
                .containsExactly(OTHER_KAKAO_USER_ID);
    }

    private SocialLoginResponse login(String kakaoUserId) {
        return socialLoginService.login(
                new SocialLoginRequest(SocialProvider.KAKAO, kakaoUserId, "nonce"));
    }

    private Long signUp(String kakaoUserId) {
        TokenResponse tokens =
                signupService.signup(
                        new SignupRequest(
                                login(kakaoUserId).signupToken(),
                                List.of(
                                        new TermsAgreementRequest(TermsType.SERVICE, "1"),
                                        new TermsAgreementRequest(TermsType.PRIVACY, "1"),
                                        new TermsAgreementRequest(TermsType.PRICE_DATA, "1"))));
        return Long.valueOf(jwtDecoder.decode(tokens.accessToken()).getSubject());
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    @ComponentScan(
            basePackageClasses = {TokenService.class, TermsService.class, WithdrawalService.class})
    static class Services {}
}
