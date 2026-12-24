package com.salect.user;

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
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
                                          {"type": "SERVICE", "title": "이용약관", "version": "1",
                                           "agreedAt": "2026-12-22T05:12:00Z"},
                                          {"type": "PRIVACY", "title": "개인정보", "version": "1",
                                           "agreedAt": "2026-12-22T05:12:00Z"}]}
                                        """,
                                        JsonCompareMode.STRICT));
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
        response.andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"provider": %s, "musinsaGrade": %s, "budget": %s,
                                         "notificationSettings":
                                           {"recombination": true, "couponDeadline": true}}
                                        """
                                                .formatted(provider, musinsaGrade, budget),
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
                                  {"type": "PRIVACY", "version": "1"}]}
                                """
                                        .formatted(signupToken))),
                "$.accessToken");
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
