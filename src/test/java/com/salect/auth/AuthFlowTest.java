package com.salect.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import com.salect.support.FakeKakao;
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
@Sql(statements = "truncate users, signup_tickets restart identity cascade")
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
    @DisplayName("설정된 현재 약관 세 종류를 공개 API로 준다")
    void terms_areServedFromConfiguration() throws Exception {
        mockMvc.perform(get("/api/v1/terms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[2].type").value("PRICE_DATA"));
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
                                  {"type": "PRIVACY", "version": "1"},
                                  {"type": "PRICE_DATA", "version": "1"}]}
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
