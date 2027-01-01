package com.salect.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import com.salect.support.FakeApple;
import com.salect.support.FakeKakao;
import com.sun.net.httpserver.HttpHandler;
import com.zaxxer.hikari.HikariDataSource;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 가짜 애플로 가입부터 탈퇴까지를 HTTP 요청, 애플 호출, 실제 PostgreSQL까지 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, signup_tickets, social_unlink_tasks restart identity cascade")
@ExtendWith(OutputCaptureExtension.class)
class AppleFlowTest {

    private static final FakeApple APPLE = new FakeApple();
    private static final FakeKakao KAKAO = new FakeKakao();
    private static final String USER_ID = "001234.abcdef0123456789.0123";
    private static final String NONCE = "nonce-value";
    private static final List<String> MEMBER_TABLES =
            List.of(
                    "users",
                    "social_accounts",
                    "terms_agreements",
                    "refresh_tokens",
                    "signup_tickets");

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DataSource dataSource;

    @DynamicPropertySource
    static void socialProperties(DynamicPropertyRegistry registry) {
        registry.add("salect.apple.bundle-id", () -> FakeApple.BUNDLE_ID);
        registry.add("salect.apple.jwk-set-uri", APPLE::jwkSetUri);
        registry.add("salect.apple.revoke.team-id", () -> FakeApple.TEAM_ID);
        registry.add("salect.apple.revoke.key-id", () -> FakeApple.KEY_ID);
        registry.add("salect.apple.revoke.private-key", FakeApple::privateKeyPem);
        registry.add("salect.apple.revoke.token-uri", () -> APPLE.uri("/auth/token"));
        registry.add("salect.apple.revoke.revoke-uri", () -> APPLE.uri("/auth/revoke"));
        registry.add("salect.kakao.native-app-key", () -> FakeKakao.APP_KEY);
        registry.add("salect.kakao.jwk-set-uri", KAKAO::jwkSetUri);
    }

    @BeforeEach
    void setUp() {
        APPLE.clearRequests();
        APPLE.onToken(APPLE.issueTokensFor(USER_ID));
        APPLE.onRevoke(FakeApple.respond(200, ""));
    }

    @AfterAll
    static void tearDown() {
        APPLE.close();
        KAKAO.close();
    }

    @Test
    @DisplayName("신규 가입, 재로그인, 재발급, 로그아웃, 탈퇴가 순서대로 된다")
    void newUser_goesThroughWholeLifecycle() throws Exception {
        signUp().andExpect(status().isCreated());
        ResultActions loggedIn =
                login("APPLE", APPLE.idToken(USER_ID, NONCE))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.status").value("LOGGED_IN"));
        ResultActions refreshed =
                refresh(read(loggedIn, "$.tokens.refreshToken")).andExpect(status().isOk());
        String accessToken = read(refreshed, "$.accessToken");
        String refreshToken = read(refreshed, "$.refreshToken");
        mockMvc.perform(
                        post("/api/v1/auth/logout")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"refreshToken\": \"%s\"}".formatted(refreshToken)))
                .andExpect(status().isNoContent());
        expectError(refresh(refreshToken), "A004");

        expectWithdrawn(withdraw(accessToken, FakeApple.AUTHORIZATION_CODE), false);

        // 이미 탈퇴한 회원이면 애플을 다시 부르지 않고 실패로 알리지도 않는다
        expectWithdrawn(withdraw(accessToken, FakeApple.AUTHORIZATION_CODE), false);
        assertThat(APPLE.requestedPaths()).containsExactly("/auth/token", "/auth/revoke");
        assertEverythingDeleted();
        login("APPLE", APPLE.idToken(USER_ID, NONCE))
                .andExpect(jsonPath("$.status").value("SIGNUP_REQUIRED"));
    }

    @Test
    @DisplayName("카카오 토큰을 APPLE로, 애플 토큰을 KAKAO로 보내면 A005다")
    void login_otherProvidersToken_returnsA005() throws Exception {
        expectError(login("APPLE", KAKAO.idToken("1001", NONCE)), "A005");
        expectError(login("KAKAO", APPLE.idToken(USER_ID, NONCE)), "A005");
    }

    static Stream<Arguments> appleFailures() {
        HttpHandler hang = exchange -> FakeKakao.sleep(5_000);
        HttpHandler revoked = FakeApple.respond(200, "");
        HttpHandler tokens = APPLE.issueTokensFor(USER_ID);
        return Stream.of(
                Arguments.of(
                        Named.of("잘못된 코드", FakeApple.respond(400, "{\"error\":\"invalid_grant\"}")),
                        revoked),
                Arguments.of(Named.of("교환 500", FakeApple.respond(500, "")), revoked),
                Arguments.of(Named.of("교환 응답 깨짐", FakeApple.respond(200, "{")), revoked),
                Arguments.of(Named.of("교환 시간 초과", hang), revoked),
                Arguments.of(
                        Named.of("다른 애플 계정", APPLE.issueTokensFor("009999.other.9999")), revoked),
                Arguments.of(tokens, Named.of("폐기 500", FakeApple.respond(500, ""))),
                Arguments.of(tokens, Named.of("폐기 시간 초과", hang)));
    }

    @ParameterizedTest
    @MethodSource("appleFailures")
    @DisplayName("애플이 실패하면 200으로 실패를 알리고, 회원 데이터와 재시도 대상이 남지 않으며, 로그에 민감값이 없다")
    void withdraw_appleFails_stillDeletes(
            HttpHandler token, HttpHandler revoke, CapturedOutput output) throws Exception {
        String accessToken = read(signUp(), "$.accessToken");
        APPLE.onToken(token);
        APPLE.onRevoke(revoke);

        expectWithdrawn(withdraw(accessToken, FakeApple.AUTHORIZATION_CODE), true);

        assertEverythingDeleted();
        assertThat(output.getAll())
                .contains("애플 연결 끊기 실패")
                .doesNotContain(FakeApple.AUTHORIZATION_CODE)
                .doesNotContain(FakeApple.REFRESH_TOKEN)
                .doesNotContain(USER_ID);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "secret-code\u0095")
    @DisplayName("인가 코드가 없거나 허용되지 않는 문자가 있으면 애플을 부르지 않고 실패로 알리며, 데이터는 모두 지워진다")
    void withdraw_withoutUsableCode_stillDeletes(String code) throws Exception {
        String accessToken = read(signUp(), "$.accessToken");

        expectWithdrawn(withdraw(accessToken, code), true);

        assertThat(APPLE.requests()).isEmpty();
        assertEverythingDeleted();
    }

    @Test
    @DisplayName("애플 응답을 기다리는 동안 DB 커넥션을 잡고 있지 않는다")
    void withdraw_whileCallingApple_holdsNoConnection() throws Exception {
        String accessToken = read(signUp(), "$.accessToken");
        HikariDataSource pool = dataSource.unwrap(HikariDataSource.class);
        AtomicInteger activeConnections = new AtomicInteger(-1);
        APPLE.onRevoke(
                exchange -> {
                    activeConnections.set(pool.getHikariPoolMXBean().getActiveConnections());
                    FakeApple.respond(200, "").handle(exchange);
                });

        expectWithdrawn(withdraw(accessToken, FakeApple.AUTHORIZATION_CODE), false);

        assertThat(activeConnections).hasValue(0);
    }

    private void assertEverythingDeleted() {
        assertThat(MEMBER_TABLES).allSatisfy(table -> assertThat(count(table)).as(table).isZero());
        assertThat(count("social_unlink_tasks")).isZero();
    }

    private ResultActions signUp() throws Exception {
        String signupToken =
                read(
                        login("APPLE", APPLE.idToken(USER_ID, NONCE))
                                .andExpect(jsonPath("$.status").value("SIGNUP_REQUIRED")),
                        "$.signupToken");
        return postJson(
                "/api/v1/auth/signup",
                """
                {"signupToken": "%s", "agreements": [
                  {"type": "SERVICE", "version": "1"},
                  {"type": "AGE_OVER_14", "version": "1"}]}
                """
                        .formatted(signupToken));
    }

    private ResultActions login(String provider, String idToken) throws Exception {
        return postJson(
                "/api/v1/auth/social/login",
                """
                {"provider": "%s", "idToken": "%s", "nonce": "%s"}
                """
                        .formatted(provider, idToken, NONCE));
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return postJson(
                "/api/v1/auth/refresh", "{\"refreshToken\": \"%s\"}".formatted(refreshToken));
    }

    private ResultActions withdraw(String accessToken, String code) throws Exception {
        MockHttpServletRequestBuilder request =
                delete("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
        if (code != null) {
            request.header("Apple-Authorization-Code", code);
        }
        return mockMvc.perform(request);
    }

    private static void expectWithdrawn(ResultActions response, boolean isAppleUnlinkFailed)
            throws Exception {
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.isAppleUnlinkFailed").value(isAppleUnlinkFailed));
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static void expectError(ResultActions response, String code) throws Exception {
        response.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(code));
    }

    private static String read(ResultActions response, String path) throws Exception {
        return JsonPath.read(response.andReturn().getResponse().getContentAsString(), path);
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
