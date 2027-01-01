package com.salect.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasEntry;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import com.salect.support.FakeKakao;
import java.util.Collections;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

/** 가짜 카카오가 서명한 ID 토큰으로 가입부터 로그아웃까지를 HTTP로 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, signup_tickets, social_unlink_tasks restart identity cascade")
class AuthFlowTest {

    private static final FakeKakao KAKAO = new FakeKakao();
    private static final String NONCE = "nonce-value";

    @Autowired private MockMvc mockMvc;
    @Autowired private JsonMapper jsonMapper;
    @Autowired private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void kakaoProperties(DynamicPropertyRegistry registry) {
        registry.add("salect.kakao.native-app-key", () -> FakeKakao.APP_KEY);
        registry.add("salect.kakao.jwk-set-uri", KAKAO::jwkSetUri);
        registry.add("salect.kakao.unlink.admin-key", () -> "");
        registry.add("salect.kakao.unlink.uri", KAKAO::unlinkUri);
    }

    @AfterAll
    static void tearDown() {
        KAKAO.close();
    }

    @Test
    @DisplayName("신규 가입, 재로그인, 재발급, 로그아웃이 순서대로 된다")
    void newUser_signsUpLogsInRefreshesAndLogsOut() throws Exception {
        String signupToken =
                read(
                        login(KAKAO.idToken("1001", NONCE))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.status").value("SIGNUP_REQUIRED")),
                        "$.signupToken");
        signup(signupToken).andExpect(status().isCreated());

        ResultActions loggedIn =
                login(KAKAO.idToken("1001", NONCE))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.status").value("LOGGED_IN"));
        String firstRefreshToken = read(loggedIn, "$.tokens.refreshToken");

        ResultActions refreshed = refresh(firstRefreshToken).andExpect(status().isOk());
        String accessToken = read(refreshed, "$.accessToken");
        String refreshToken = read(refreshed, "$.refreshToken");

        mockMvc.perform(
                        post("/api/v1/auth/logout")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(toJson(Map.of("refreshToken", refreshToken))))
                .andExpect(status().isNoContent());
        expectError(refresh(refreshToken), 401, "A004");
    }

    @Test
    @DisplayName("60초가 지난 토큰이 재사용되면 401 응답과 함께 최신 토큰까지 폐기된다")
    void reusedRefreshToken_revokesLatestToken() throws Exception {
        String signupToken = read(login(KAKAO.idToken("1002", NONCE)), "$.signupToken");
        String first = read(signup(signupToken), "$.refreshToken");
        String latest = read(refresh(first), "$.refreshToken");
        jdbc.update("update refresh_tokens set used_at = used_at - interval '61 seconds'");

        expectError(refresh(first), 401, "A004");
        expectError(refresh(latest), 401, "A004");
    }

    @Test
    @DisplayName("카카오가 서명하지 않은 ID 토큰은 A005다")
    void login_forgedIdToken_returnsA005() throws Exception {
        String forged =
                FakeKakao.sign(
                        FakeKakao.claims("1003", NONCE).build(),
                        FakeKakao.newKey(KAKAO.key().getKeyID()));

        expectError(login(forged), 401, "A005");
    }

    @Test
    @DisplayName("어드민 키가 없으면 카카오를 부르지 않고 탈퇴시키고, 재시도 대상 1건을 남긴다")
    void withdraw_withoutAdminKey_leavesTask() throws Exception {
        String signupToken = read(login(KAKAO.idToken("1004", NONCE)), "$.signupToken");
        String accessToken = read(signup(signupToken), "$.accessToken");

        mockMvc.perform(
                        delete("/api/v1/users/me")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isAppleUnlinkFailed").value(false));

        assertThat(KAKAO.unlinkRequests()).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from social_unlink_tasks", Integer.class))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("설정된 현재 약관 네 종류를 화면 순서대로 공개 API로 주고, 링크가 없으면 url은 null이다")
    void terms_areServedFromConfiguration() throws Exception {
        mockMvc.perform(get("/api/v1/terms"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$[*].type")
                                .value(
                                        contains(
                                                "SERVICE",
                                                "AGE_OVER_14",
                                                "BENEFIT_NOTIFICATION",
                                                "PRIVACY")))
                .andExpect(
                        jsonPath("$[1]")
                                .value(
                                        allOf(
                                                hasEntry("url", null),
                                                hasEntry("isAgreementNeeded", true))));
    }

    @Test
    @DisplayName("없어진 약관(PRICE_DATA)을 보내면 C001이고 회원이 생기지 않는다")
    void signup_withRemovedTerms_fails() throws Exception {
        String signupToken = read(login(KAKAO.idToken("1005", NONCE)), "$.signupToken");

        ResultActions response =
                mockMvc.perform(
                        post("/api/v1/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"signupToken": "%s", "agreements": [
                                          {"type": "SERVICE", "version": "1"},
                                          {"type": "AGE_OVER_14", "version": "1"},
                                          {"type": "PRICE_DATA", "version": "1"}]}
                                        """
                                                .formatted(signupToken)));

        expectError(response, 400, "C001");
        assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isZero();
    }

    @Test
    @DisplayName("약관을 21개 보내면 C001이고 회원이 생기지 않으며, 같은 signupToken으로 다시 가입할 수 있다")
    void signup_withTooManyAgreements_canBeRetried() throws Exception {
        String signupToken = read(login(KAKAO.idToken("1006", NONCE)), "$.signupToken");
        String agreements =
                String.join(
                        ",",
                        Collections.nCopies(21, "{\"type\": \"SERVICE\", \"version\": \"1\"}"));

        ResultActions response =
                mockMvc.perform(
                        post("/api/v1/auth/signup")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"signupToken\": \"%s\", \"agreements\": [%s]}"
                                                .formatted(signupToken, agreements)));

        expectError(response, 400, "C001");
        assertThat(jdbc.queryForObject("select count(*) from users", Integer.class)).isZero();
        signup(signupToken).andExpect(status().isCreated());
    }

    private ResultActions login(String idToken) throws Exception {
        return postJson(
                "/api/v1/auth/social/login",
                Map.of("provider", "KAKAO", "idToken", idToken, "nonce", NONCE));
    }

    private ResultActions signup(String signupToken) throws Exception {
        return mockMvc.perform(
                post("/api/v1/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"signupToken": "%s", "agreements": [
                                  {"type": "SERVICE", "version": "1"},
                                  {"type": "AGE_OVER_14", "version": "1"}]}
                                """
                                        .formatted(signupToken)));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return postJson("/api/v1/auth/refresh", Map.of("refreshToken", refreshToken));
    }

    private ResultActions postJson(String path, Map<String, String> body) throws Exception {
        return mockMvc.perform(
                post(path).contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private String toJson(Map<String, String> body) {
        return jsonMapper.writeValueAsString(body);
    }

    private static void expectError(ResultActions response, int status, String code)
            throws Exception {
        response.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private static String read(ResultActions response, String path) throws Exception {
        return JsonPath.read(response.andReturn().getResponse().getContentAsString(), path);
    }
}
