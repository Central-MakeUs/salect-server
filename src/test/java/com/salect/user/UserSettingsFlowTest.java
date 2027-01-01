package com.salect.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import com.salect.support.FakeApple;
import com.salect.support.FakeKakao;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 가입한 회원이 예산과 등급을 저장하고 내 정보와 동의 내역을 보는 흐름을 HTTP 요청부터 실제 PostgreSQL까지 이어서 확인한다. */
@SpringBootTest(
        properties = {
            "salect.demo-login.enabled=true",
            "salect.demo-login.id=test-reviewer",
            "salect.demo-login.password=" + UserSettingsFlowTest.DEMO_PASSWORD,
            "salect.demo-login.items=[{\"brand\": \"브랜드\", \"name\": \"니트\","
                    + " \"category\": \"TOP\", \"salePrice\": 10000}]"
        })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(
        statements =
                "truncate users, signup_tickets, social_unlink_tasks, products"
                        + " restart identity cascade")
class UserSettingsFlowTest {

    static final String DEMO_PASSWORD = "test-only-password-0123456789";

    private static final FakeKakao KAKAO = new FakeKakao();
    private static final FakeApple APPLE = new FakeApple();
    private static final String ME = "/api/v1/users/me";
    private static final String BUDGET = ME + "/budget";
    private static final String MUSINSA_GRADE = ME + "/musinsa-grade";
    private static final String TERMS_AGREEMENTS = ME + "/terms-agreements";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void socialProperties(DynamicPropertyRegistry registry) {
        registry.add("salect.kakao.native-app-key", () -> FakeKakao.APP_KEY);
        registry.add("salect.kakao.jwk-set-uri", KAKAO::jwkSetUri);
        registry.add("salect.apple.bundle-id", () -> FakeApple.BUNDLE_ID);
        registry.add("salect.apple.jwk-set-uri", APPLE::jwkSetUri);
    }

    @AfterAll
    static void tearDown() {
        KAKAO.close();
        APPLE.close();
    }

    @ParameterizedTest
    @CsvSource({"KAKAO", "APPLE"})
    @DisplayName("새 회원의 등급과 예산은 null이고, 저장하면 다시 로그인해도 그대로다")
    void settings_saved_remainAfterLogin(String provider) throws Exception {
        String token = signUp(provider, "1001");
        expectMe(call(get(ME), token), "\"" + provider + "\"", null, null);

        expectMe(call(putBudget(300_000), token), "\"" + provider + "\"", null, 300_000);
        expectMe(call(putGrade(3), token), "\"" + provider + "\"", 3, 300_000);

        String newToken = read(login(provider, "1001"), "$.tokens.accessToken");
        expectMe(call(get(ME), newToken), "\"" + provider + "\"", 3, 300_000);
    }

    @Test
    @DisplayName("데모 회원도 저장할 수 있고, provider는 null이며, 탈퇴 뒤 새로 만들어지면 두 값이 null이다")
    void demoUser_savesSettings_untilWithdrawal() throws Exception {
        String token = demoLogin();
        call(putBudget(300_000), token);
        expectMe(call(putGrade(3), token), "null", 3, 300_000);

        call(delete(ME), token).andExpect(status().isOk());

        expectMe(call(get(ME), demoLogin()), "null", null, null);
    }

    @Test
    @DisplayName("이름과 함께 가입하면 앞뒤 공백을 지운 이름이 내 정보 조회와 모든 설정 저장 응답에 나온다")
    void signUp_withName_returnsStrippedName() throws Exception {
        String token = read(signUpWith(signupToken("1001"), "\"  테스트 이름　\""), "$.accessToken");

        for (MockHttpServletRequestBuilder request :
                List.of(
                        get(ME),
                        putBudget(300_000),
                        putGrade(3),
                        json(
                                put(ME + "/notification-settings"),
                                "{\"recombination\": true, \"couponDeadline\": false}"))) {
            call(request, token)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("테스트 이름"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"\"", "\" \\t　\""})
    @DisplayName("이름이 null이거나 공백뿐이어도 가입되고 이름은 null이다")
    void signUp_blankName_savesNull(String name) throws Exception {
        ResultActions signedUp = signUpWith(signupToken("1001"), name);

        signedUp.andExpect(status().isCreated());
        expectMe(call(get(ME), read(signedUp, "$.accessToken")), "\"KAKAO\"", null, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\\u0000", "\\ud800"})
    @DisplayName("저장할 수 없는 이름은 400(C001)이고, 같은 signupToken으로 다시 가입할 수 있다")
    void signUp_unstorableName_keepsSignupToken(String character) throws Exception {
        String signupToken = signupToken("1001");

        signUpWith(signupToken, "\"이름" + character + "\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        signUpWith(signupToken, "\"이름\"").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("이름은 공백을 지운 뒤 100자까지 받고, 101자로 거절된 signupToken은 다시 쓸 수 있다")
    void signUp_tooLongName_keepsSignupToken() throws Exception {
        String signupToken = signupToken("1001");
        String longest = "가".repeat(100);

        signUpWith(signupToken, "\"" + longest + "나\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        String token = read(signUpWith(signupToken, "\" " + longest + " \""), "$.accessToken");
        call(get(ME), token).andExpect(jsonPath("$.name").value(longest));
    }

    @Test
    @DisplayName("탈퇴하면 이름도 DB에서 사라진다")
    void withdraw_deletesName() throws Exception {
        String token = read(signUpWith(signupToken("1001"), "\"테스트 이름\""), "$.accessToken");
        assertThat(countUsersNamed("테스트 이름")).isEqualTo(1);

        call(delete(ME), token).andExpect(status().isOk());

        assertThat(countUsersNamed("테스트 이름")).isZero();
    }

    @Test
    @DisplayName("Swagger 문서에 가입 요청의 약관은 20개까지, 이름은 선택 값, 내 정보의 이름은 null일 수 있는 값으로 나온다")
    void name_documented() throws Exception {
        String schemas = "$.components.schemas.";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(
                        jsonPath(schemas + "SignupRequest.required")
                                .value(containsInAnyOrder("signupToken", "agreements")))
                .andExpect(
                        jsonPath(schemas + "SignupRequest.properties.name.type")
                                .value(containsInAnyOrder("string", "null")))
                .andExpect(jsonPath(schemas + "SignupRequest.properties.name.maxLength").value(100))
                .andExpect(
                        jsonPath(schemas + "SignupRequest.properties.agreements.maxItems")
                                .value(20))
                .andExpect(
                        jsonPath(schemas + "UserResponse.properties.name.type")
                                .value(containsInAnyOrder("string", "null")));
    }

    @Test
    @DisplayName("동의 내역은 본인 것만 약관 순서대로 나온다")
    void termsAgreements_returnsOwnOnly() throws Exception {
        signUp("KAKAO", "2002");
        String token = signUp("KAKAO", "1001");
        jdbc.update("update terms_agreements set agreed_at = '2026-12-22T05:12:00.987654Z'");

        call(get(TERMS_AGREEMENTS), token)
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"agreements": [
                                          {"type": "SERVICE", "title": "이용약관 및 운영정책", "version": "1",
                                           "agreedAt": "2026-12-22T05:12:00Z"},
                                          {"type": "AGE_OVER_14", "title": "만 14세 이상 확인", "version": "1",
                                           "agreedAt": "2026-12-22T05:12:00Z"}]}
                                        """,
                                        JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("예전에 개인정보 처리방침에 동의한 회원도 다시 로그인해 내 정보와 그때의 동의를 보고 탈퇴할 수 있다")
    void oldUser_withPrivacyAgreement_worksUntilWithdrawal() throws Exception {
        signUp("KAKAO", "1001");
        jdbc.update("update terms_agreements set type = 'PRIVACY' where type = 'AGE_OVER_14'");

        String token = read(login("KAKAO", "1001"), "$.tokens.accessToken");

        expectMe(call(get(ME), token), "\"KAKAO\"", null, null);
        call(get(TERMS_AGREEMENTS), token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agreements[*].type").value(contains("SERVICE", "PRIVACY")))
                .andExpect(jsonPath("$.agreements[1].title").value("개인정보 처리방침"));
        call(delete(ME), token).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select count(*) from terms_agreements", Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("혜택 알림에 동의하고 가입하면 내 정보에 나오고, 철회하면 꺼지지만 동의 내역은 남는다")
    void benefit_agreedAtSignup_canBeTurnedOff() throws Exception {
        String token =
                read(
                        mockMvc.perform(
                                json(
                                        post("/api/v1/auth/signup"),
                                        """
                                        {"signupToken": "%s", "agreements": [
                                          {"type": "SERVICE", "version": "1"},
                                          {"type": "AGE_OVER_14", "version": "1"},
                                          {"type": "BENEFIT_NOTIFICATION", "version": "1"}]}
                                        """
                                                .formatted(signupToken("1001")))),
                        "$.accessToken");
        call(get(ME), token)
                .andExpect(jsonPath("$.notificationSettings.benefit").value(true))
                .andExpect(jsonPath("$.notificationSettings.benefitChangedAt").isNotEmpty());

        call(
                        json(
                                put(ME + "/notification-settings"),
                                "{\"recombination\": true, \"couponDeadline\": true,"
                                        + " \"benefit\": false}"),
                        token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notificationSettings.benefit").value(false))
                .andExpect(jsonPath("$.notificationSettings.recombination").value(true));

        call(get(TERMS_AGREEMENTS), token)
                .andExpect(
                        jsonPath("$.agreements[*].type")
                                .value(contains("SERVICE", "AGE_OVER_14", "BENEFIT_NOTIFICATION")));
    }

    @Test
    @DisplayName("개인정보 처리방침의 동의를 보내면 U001이고, 같은 signupToken으로 다시 가입할 수 있다")
    void signUp_withPrivacyAgreement_isRejected() throws Exception {
        String signupToken = signupToken("1001");

        mockMvc.perform(
                        json(
                                post("/api/v1/auth/signup"),
                                """
                                {"signupToken": "%s", "agreements": [
                                  {"type": "SERVICE", "version": "1"},
                                  {"type": "AGE_OVER_14", "version": "1"},
                                  {"type": "PRIVACY", "version": "1"}]}
                                """
                                        .formatted(signupToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("U001"));

        signUpWith(signupToken, "null").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Swagger 문서에 혜택 알림은 선택 값으로, 바꾼 시각과 약관 링크는 null일 수 있는 값으로 나온다")
    void benefitAndTerms_documented() throws Exception {
        String schemas = "$.components.schemas.";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(
                        jsonPath(schemas + "NotificationSettingsUpdateRequest.required")
                                .value(containsInAnyOrder("recombination", "couponDeadline")))
                .andExpect(
                        jsonPath(
                                        schemas
                                                + "NotificationSettingsUpdateRequest.properties.benefit.type")
                                .value(containsInAnyOrder("boolean", "null")))
                .andExpect(
                        jsonPath(
                                        schemas
                                                + "NotificationSettingsResponse.properties.benefitChangedAt.type")
                                .value(containsInAnyOrder("string", "null")))
                .andExpect(
                        jsonPath(schemas + "TermsResponse.properties.url.type")
                                .value(containsInAnyOrder("string", "null")));
    }

    @Test
    @DisplayName("탈퇴한 회원의 토큰으로는 네 API가 모두 401(A001)이다")
    void withdrawnUser_isUnauthorized() throws Exception {
        String token = signUp("KAKAO", "1001");
        call(delete(ME), token).andExpect(status().isOk());

        expectUnauthorized(call(get(ME), token));
        expectUnauthorized(call(putBudget(300_000), token));
        expectUnauthorized(call(putGrade(3), token));
        expectUnauthorized(call(get(TERMS_AGREEMENTS), token));
    }

    @Test
    @DisplayName("Swagger 문서에 네 API와 에러, null일 수 있는 값이 나온다")
    void settings_documented() throws Exception {
        String user = "$.components.schemas.UserResponse.properties";
        ResultActions docs = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        for (String operation :
                new String[] {
                    operation(ME, "get"),
                    operation(BUDGET, "put"),
                    operation(MUSINSA_GRADE, "put"),
                    operation(TERMS_AGREEMENTS, "get")
                }) {
            docs.andExpect(jsonPath(operation + ".summary").isNotEmpty())
                    .andExpect(jsonPath(operation + ".parameters").doesNotExist())
                    .andExpect(jsonPath(operation + ".responses['200']").exists())
                    .andExpect(jsonPath(example(operation, "401", "A001")).exists())
                    .andExpect(jsonPath(example(operation, "401", "A003")).exists());
        }
        docs.andExpect(jsonPath(example(operation(BUDGET, "put"), "400", "C001")).exists())
                .andExpect(
                        jsonPath(example(operation(MUSINSA_GRADE, "put"), "400", "C001")).exists())
                .andExpect(
                        jsonPath(user + ".provider.type")
                                .value(containsInAnyOrder("string", "null")))
                .andExpect(
                        jsonPath(user + ".musinsaGrade.type")
                                .value(containsInAnyOrder("integer", "null")))
                .andExpect(
                        jsonPath(user + ".budget.type")
                                .value(containsInAnyOrder("integer", "null")))
                .andExpect(
                        jsonPath("$.components.schemas.BudgetUpdateRequest.properties.budget.type")
                                .value("integer"));
    }

    private static String operation(String path, String method) {
        return "$.paths['%s'].%s".formatted(path, method);
    }

    private static String example(String operation, String status, String code) {
        return operation
                + ".responses['%s'].content['application/problem+json'].examples.%s"
                        .formatted(status, code);
    }

    private static void expectMe(
            ResultActions response, String provider, Integer musinsaGrade, Integer budget)
            throws Exception {
        response.andExpect(status().isOk());
        String budgetUpdatedAt = read(response, "$.budgetUpdatedAt");
        assertThat(budgetUpdatedAt == null).isEqualTo(budget == null);
        response.andExpect(
                content()
                        .json(
                                """
                                        {"provider": %s, "name": null, "musinsaGrade": %s, "budget": %s,
                                         "budgetUpdatedAt": %s,
                                         "notificationSettings":
                                           {"recombination": true, "couponDeadline": true,
                                            "benefit": false, "benefitChangedAt": null}}
                                        """
                                        .formatted(
                                                provider,
                                                musinsaGrade,
                                                budget,
                                                budgetUpdatedAt == null
                                                        ? null
                                                        : "\"" + budgetUpdatedAt + "\""),
                                JsonCompareMode.STRICT));
    }

    private static void expectUnauthorized(ResultActions response) throws Exception {
        response.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("A001"));
    }

    private String signUp(String provider, String userId) throws Exception {
        String signupToken = read(login(provider, userId), "$.signupToken");
        return read(
                mockMvc.perform(
                        json(
                                post("/api/v1/auth/signup"),
                                """
                                {"signupToken": "%s", "agreements": [
                                  {"type": "SERVICE", "version": "1"},
                                  {"type": "AGE_OVER_14", "version": "1"}]}
                                """
                                        .formatted(signupToken))),
                "$.accessToken");
    }

    private String signupToken(String userId) throws Exception {
        return read(login("KAKAO", userId), "$.signupToken");
    }

    /** name은 JSON 값 그대로 넣는다. */
    private ResultActions signUpWith(String signupToken, String name) throws Exception {
        return mockMvc.perform(
                json(
                        post("/api/v1/auth/signup"),
                        """
                        {"signupToken": "%s", "name": %s, "agreements": [
                          {"type": "SERVICE", "version": "1"},
                          {"type": "AGE_OVER_14", "version": "1"}]}
                        """
                                .formatted(signupToken, name)));
    }

    private Integer countUsersNamed(String name) {
        return jdbc.queryForObject(
                "select count(*) from users where name = ?", Integer.class, name);
    }

    private ResultActions login(String provider, String userId) throws Exception {
        String idToken =
                provider.equals("KAKAO")
                        ? KAKAO.idToken(userId, "nonce")
                        : APPLE.idToken(userId, "nonce");
        return mockMvc.perform(
                json(
                        post("/api/v1/auth/social/login"),
                        "{\"provider\": \"%s\", \"idToken\": \"%s\", \"nonce\": \"nonce\"}"
                                .formatted(provider, idToken)));
    }

    private String demoLogin() throws Exception {
        return read(
                mockMvc.perform(
                        json(
                                post("/api/v1/auth/demo/login"),
                                "{\"loginId\": \"test-reviewer\", \"password\": \"%s\"}"
                                        .formatted(DEMO_PASSWORD))),
                "$.accessToken");
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token)
            throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private static MockHttpServletRequestBuilder putBudget(int budget) {
        return json(put(BUDGET), "{\"budget\": %d}".formatted(budget));
    }

    private static MockHttpServletRequestBuilder putGrade(int musinsaGrade) {
        return json(put(MUSINSA_GRADE), "{\"musinsaGrade\": %d}".formatted(musinsaGrade));
    }

    private static MockHttpServletRequestBuilder json(
            MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String read(ResultActions response, String path) throws Exception {
        return JsonPath.read(response.andReturn().getResponse().getContentAsString(), path);
    }
}
