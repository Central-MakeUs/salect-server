package com.salect.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.domain.SocialProvider;
import com.salect.auth.service.AccessTokenIssuer;
import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import com.salect.terms.domain.TermsType;
import com.salect.terms.dto.TermsAgreementResponse;
import com.salect.terms.dto.TermsAgreementsResponse;
import com.salect.user.dto.NotificationSettingsResponse;
import com.salect.user.dto.UserResponse;
import com.salect.user.dto.WithdrawalResponse;
import com.salect.user.service.UserService;
import com.salect.user.service.WithdrawalService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
@ExtendWith(OutputCaptureExtension.class)
class UserControllerTest {

    private static final String BUDGET = "/api/v1/users/me/budget";
    private static final String MUSINSA_GRADE = "/api/v1/users/me/musinsa-grade";

    private static final String NOTIFICATION_SETTINGS = "/api/v1/users/me/notification-settings";
    private static final Instant UPDATED_AT = Instant.parse("2026-12-30T05:12:00.987Z");
    private static final NotificationSettingsResponse BOTH_ON =
            new NotificationSettingsResponse(true, true, false, null);

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @MockitoBean private WithdrawalService withdrawalService;
    @MockitoBean private UserService userService;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("탈퇴는 인증된 회원 번호로 처리하고, 200과 isAppleUnlinkFailed 하나만 담은 본문을 준다")
    void withdraw_authenticated_returnsAppleUnlinkResult(boolean isAppleUnlinkFailed)
            throws Exception {
        given(withdrawalService.withdraw(42L, null))
                .willReturn(new WithdrawalResponse(isAppleUnlinkFailed));

        mockMvc.perform(withdrawWith(Clock.systemUTC()))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        "{\"isAppleUnlinkFailed\": %s}"
                                                .formatted(isAppleUnlinkFailed),
                                        JsonCompareMode.STRICT));

        then(withdrawalService).should().withdraw(42L, null);
    }

    @Test
    @DisplayName("Apple-Authorization-Code 헤더가 있으면 탈퇴에 넘긴다")
    void withdraw_withAppleCode_passesCode() throws Exception {
        mockMvc.perform(
                        withdrawWith(Clock.systemUTC())
                                .header("Apple-Authorization-Code", "c0a1b2.0.code"))
                .andExpect(status().isOk());

        then(withdrawalService).should().withdraw(42L, "c0a1b2.0.code");
    }

    @Test
    @DisplayName("헤더에 허용되지 않는 문자가 있으면 코드가 없는 것으로 보고 탈퇴시키며, 값을 로그에 남기지 않는다")
    void withdraw_withRejectedAppleCode_proceedsWithoutCode(CapturedOutput output)
            throws Exception {
        mockMvc.perform(
                        withdrawWith(Clock.systemUTC())
                                .header("Apple-Authorization-Code", "secret-code\u0095"))
                .andExpect(status().isOk());

        then(withdrawalService).should().withdraw(42L, null);
        assertThat(output.getAll()).doesNotContain("secret-code");
    }

    @Test
    @DisplayName("Access Token 없이 탈퇴하면 401(A001)이다")
    void withdraw_withoutAuth_returnsUnauthorized() throws Exception {
        mockMvc.perform(delete("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));

        then(withdrawalService).should(never()).withdraw(any(), any());
    }

    @Test
    @DisplayName("만료된 Access Token으로 탈퇴하면 401(A003)이다")
    void withdraw_expiredToken_returnsExpired() throws Exception {
        mockMvc.perform(withdrawWith(Clock.offset(Clock.systemUTC(), Duration.ofHours(-1))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A003"));

        then(withdrawalService).should(never()).withdraw(any(), any());
    }

    @Test
    @DisplayName("내 정보는 인증된 회원 번호로 조회하고, 정하지 않은 값도 null로 준다")
    void getMe_authenticated_returnsAllFields() throws Exception {
        given(userService.getMe(42L))
                .willReturn(new UserResponse(null, null, null, null, null, BOTH_ON));

        mockMvc.perform(authenticated(get("/api/v1/users/me")))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"provider": null, "name": null, "musinsaGrade": null, "budget": null,
                                         "budgetUpdatedAt": null,
                                         "notificationSettings": {"recombination": true, "couponDeadline": true,
                                           "benefit": false, "benefitChangedAt": null}}
                                        """,
                                        JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("내 정보 응답을 글자로 바꿔도 이름이 나오지 않는다")
    void userResponse_toString_masksName() {
        assertThat(
                        new UserResponse(
                                        SocialProvider.KAKAO,
                                        "secret-name",
                                        3,
                                        300_000,
                                        UPDATED_AT,
                                        BOTH_ON)
                                .toString())
                .doesNotContain("secret-name")
                .contains("budgetUpdatedAt=" + UPDATED_AT);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 300_000, 100_000_000})
    @DisplayName("범위 안의 예산은 저장하고 내 정보를 준다")
    void changeBudget_valid_returnsUser(int budget) throws Exception {
        given(userService.changeBudget(42L, budget))
                .willReturn(
                        new UserResponse(
                                SocialProvider.KAKAO, "이름", 3, budget, UPDATED_AT, BOTH_ON));

        mockMvc.perform(putJson(BUDGET, "{\"budget\": %d}".formatted(budget)))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"provider": "KAKAO", "name": "이름", "musinsaGrade": 3, "budget": %d,
                                         "budgetUpdatedAt": "2026-12-30T05:12:00Z",
                                         "notificationSettings": {"recombination": true, "couponDeadline": true,
                                           "benefit": false, "benefitChangedAt": null}}
                                        """
                                                .formatted(budget),
                                        JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"budget\": 0}",
                "{\"budget\": -1}",
                "{\"budget\": 100000001}",
                "{\"budget\": 99999999999}",
                "{\"budget\": 3.5}",
                "{\"budget\": 0.5}",
                "{\"budget\": \"300000\"}",
                "{\"budget\": \"\"}",
                "{\"budget\": true}",
                "{\"budget\": [300000]}",
                "{\"budget\": {}}",
                "{\"budget\": null}",
                "{}",
                "null",
                "{\"budget\": ",
                ""
            })
    @DisplayName("예산이 없거나 1~100000000 정수가 아니면 400(C001)이고 저장하지 않는다")
    void changeBudget_invalid_returnsBadRequest(String body) throws Exception {
        mockMvc.perform(putJson(BUDGET, body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(userService).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 9})
    @DisplayName("범위 안의 등급은 저장하고 내 정보를 준다")
    void changeMusinsaGrade_valid_returnsUser(int grade) throws Exception {
        given(userService.changeMusinsaGrade(42L, grade))
                .willReturn(
                        new UserResponse(SocialProvider.APPLE, null, grade, null, null, BOTH_ON));

        mockMvc.perform(putJson(MUSINSA_GRADE, "{\"musinsaGrade\": %d}".formatted(grade)))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"provider": "APPLE", "name": null, "musinsaGrade": %d, "budget": null,
                                         "budgetUpdatedAt": null,
                                         "notificationSettings": {"recombination": true, "couponDeadline": true,
                                           "benefit": false, "benefitChangedAt": null}}
                                        """
                                                .formatted(grade),
                                        JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"musinsaGrade\": null}", "{}"})
    @DisplayName("등급이 null이거나 없으면 선택하지 않은 상태로 되돌린다")
    void changeMusinsaGrade_nullOrMissing_clears(String body) throws Exception {
        mockMvc.perform(putJson(MUSINSA_GRADE, body)).andExpect(status().isOk());

        then(userService).should().changeMusinsaGrade(42L, null);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"musinsaGrade\": 0}",
                "{\"musinsaGrade\": 10}",
                "{\"musinsaGrade\": 3.5}",
                "{\"musinsaGrade\": \"3\"}",
                "{\"musinsaGrade\": \"\"}",
                "{\"musinsaGrade\": true}",
                "null",
                "{\"musinsaGrade\": ",
                ""
            })
    @DisplayName("등급이 1~9 정수가 아니거나 본문이 없으면 400(C001)이고 저장하지 않는다")
    void changeMusinsaGrade_invalid_returnsBadRequest(String body) throws Exception {
        mockMvc.perform(putJson(MUSINSA_GRADE, body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(userService).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("알림 설정을 이름대로 저장하고 내 정보를 준다")
    void changeNotificationSettings_valid_returnsUser() throws Exception {
        given(userService.changeNotificationSettings(42L, false, true, true))
                .willReturn(
                        new UserResponse(
                                SocialProvider.KAKAO,
                                "이름",
                                3,
                                300_000,
                                UPDATED_AT,
                                new NotificationSettingsResponse(false, true, true, UPDATED_AT)));

        mockMvc.perform(
                        putJson(
                                NOTIFICATION_SETTINGS,
                                "{\"recombination\": false, \"couponDeadline\": true,"
                                        + " \"benefit\": true}"))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"provider": "KAKAO", "name": "이름", "musinsaGrade": 3, "budget": 300000,
                                         "budgetUpdatedAt": "2026-12-30T05:12:00Z",
                                         "notificationSettings":
                                           {"recombination": false, "couponDeadline": true, "benefit": true,
                                            "benefitChangedAt": "2026-12-30T05:12:00Z"}}
                                        """,
                                        JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ", \"benefit\": null"})
    @DisplayName("혜택 알림이 없거나 null이면 그대로 두도록 null로 넘긴다")
    void changeNotificationSettings_withoutBenefit_keepsBenefit(String benefit) throws Exception {
        mockMvc.perform(
                        putJson(
                                NOTIFICATION_SETTINGS,
                                "{\"recombination\": false, \"couponDeadline\": true%s}"
                                        .formatted(benefit)))
                .andExpect(status().isOk());

        then(userService).should().changeNotificationSettings(42L, false, true, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"true\"", "\"\"", "0", "1", "[true]", "{}"})
    @DisplayName("혜택 알림이 true, false, null이 아니면 400(C001)이고 저장하지 않는다")
    void changeNotificationSettings_invalidBenefit_returnsBadRequest(String value)
            throws Exception {
        assertNotificationSettingsRejected(
                "{\"recombination\": true, \"couponDeadline\": true, \"benefit\": %s}"
                        .formatted(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"true\"", "\"\"", "0", "1", "1.0", "null", "[true]", "{}"})
    @DisplayName("알림 설정 중 하나라도 true나 false가 아니면 400(C001)이고 저장하지 않는다")
    void changeNotificationSettings_notBoolean_returnsBadRequest(String value) throws Exception {
        for (String body :
                List.of(
                        "{\"recombination\": %s, \"couponDeadline\": true}".formatted(value),
                        "{\"recombination\": true, \"couponDeadline\": %s}".formatted(value))) {
            assertNotificationSettingsRejected(body);
        }
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"recombination\": true}",
                "{\"couponDeadline\": true}",
                "{}",
                "null",
                "{\"recombination\": ",
                ""
            })
    @DisplayName("알림 설정이 빠지거나 본문이 없으면 400(C001)이고 저장하지 않는다")
    void changeNotificationSettings_missing_returnsBadRequest(String body) throws Exception {
        assertNotificationSettingsRejected(body);
    }

    @Test
    @DisplayName("동의 내역의 시각은 초 단위 UTC로 준다")
    void getTermsAgreements_authenticated_returnsAgreements() throws Exception {
        given(userService.getTermsAgreements(42L))
                .willReturn(
                        new TermsAgreementsResponse(
                                List.of(
                                        new TermsAgreementResponse(
                                                TermsType.SERVICE,
                                                "이용약관",
                                                "1",
                                                Instant.parse("2026-12-22T05:12:00.987654Z")))));

        mockMvc.perform(authenticated(get("/api/v1/users/me/terms-agreements")))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"agreements": [{"type": "SERVICE", "title": "이용약관",
                                          "version": "1", "agreedAt": "2026-12-22T05:12:00Z"}]}
                                        """,
                                        JsonCompareMode.STRICT));
    }

    static Stream<Named<Supplier<MockHttpServletRequestBuilder>>> settingRequests() {
        return Stream.of(
                Named.of("내 정보", () -> get("/api/v1/users/me")),
                Named.of("예산", () -> json(put(BUDGET), "{\"budget\": 300000}")),
                Named.of("등급", () -> json(put(MUSINSA_GRADE), "{\"musinsaGrade\": 3}")),
                Named.of(
                        "알림 설정",
                        () ->
                                json(
                                        put(NOTIFICATION_SETTINGS),
                                        "{\"recombination\": true, \"couponDeadline\": true}")),
                Named.of("동의 내역", () -> get("/api/v1/users/me/terms-agreements")));
    }

    @ParameterizedTest
    @MethodSource("settingRequests")
    @DisplayName("토큰이 없으면 401(A001), 만료됐으면 401(A003)이다")
    void settings_withoutValidToken_returnsUnauthorized(
            Supplier<MockHttpServletRequestBuilder> request) throws Exception {
        mockMvc.perform(request.get())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
        mockMvc.perform(
                        withToken(
                                request.get(),
                                Clock.offset(Clock.systemUTC(), Duration.ofHours(-1))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A003"));

        then(userService).shouldHaveNoInteractions();
    }

    private void assertNotificationSettingsRejected(String body) throws Exception {
        mockMvc.perform(putJson(NOTIFICATION_SETTINGS, body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(userService).shouldHaveNoInteractions();
    }

    private MockHttpServletRequestBuilder withdrawWith(Clock clock) {
        return withToken(delete("/api/v1/users/me"), clock);
    }

    private MockHttpServletRequestBuilder putJson(String path, String body) {
        return authenticated(json(put(path), body));
    }

    private MockHttpServletRequestBuilder authenticated(MockHttpServletRequestBuilder request) {
        return withToken(request, Clock.systemUTC());
    }

    private MockHttpServletRequestBuilder withToken(
            MockHttpServletRequestBuilder request, Clock clock) {
        String accessToken = new AccessTokenIssuer(jwtEncoder, clock).issue(42L).value();
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }

    private static MockHttpServletRequestBuilder json(
            MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
