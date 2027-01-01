package com.salect.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import com.salect.support.FakeKakao;
import com.zaxxer.hikari.HikariDataSource;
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
import org.junit.jupiter.params.provider.MethodSource;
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

/** 가입한 회원의 탈퇴를 HTTP 요청부터 가짜 카카오 호출, 실제 PostgreSQL까지 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, signup_tickets, social_unlink_tasks restart identity cascade")
@ExtendWith(OutputCaptureExtension.class)
class WithdrawalFlowTest {

    private static final FakeKakao KAKAO = new FakeKakao();
    private static final String ADMIN_KEY = "test-admin-key";
    private static final String KAKAO_USER_ID = "5550001234";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DataSource dataSource;

    @DynamicPropertySource
    static void kakaoProperties(DynamicPropertyRegistry registry) {
        registry.add("salect.kakao.native-app-key", () -> FakeKakao.APP_KEY);
        registry.add("salect.kakao.jwk-set-uri", KAKAO::jwkSetUri);
        registry.add("salect.kakao.unlink.admin-key", () -> ADMIN_KEY);
        registry.add("salect.kakao.unlink.uri", KAKAO::unlinkUri);
    }

    @BeforeEach
    void setUp() {
        KAKAO.clearUnlinkRequests();
        KAKAO.onUnlink(FakeKakao.respondUnlink(200, "{\"id\":5550001234}"));
    }

    @AfterAll
    static void tearDown() {
        KAKAO.close();
    }

    @Test
    @DisplayName("탈퇴하면 재발급은 A004, 로그인은 신규 가입 흐름이고, 같은 토큰으로 다시 탈퇴해도 200이다")
    void withdraw_success_endsMembership() throws Exception {
        ResultActions tokens = signUp();
        String accessToken = read(tokens, "$.accessToken");

        withdraw(accessToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isAppleUnlinkFailed").value(false));

        assertThat(count("users")).isZero();
        assertThat(count("social_unlink_tasks")).isZero();
        withdraw(accessToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isAppleUnlinkFailed").value(false));
        assertThat(KAKAO.unlinkRequests()).hasSize(1);
        postJson(
                        "/api/v1/auth/refresh",
                        "{\"refreshToken\": \"%s\"}".formatted(read(tokens, "$.refreshToken")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A004"));
        login().andExpect(jsonPath("$.status").value("SIGNUP_REQUIRED"));
    }

    static Stream<Named<FakeKakao.UnlinkHandler>> kakaoFailures() {
        return Stream.of(
                Named.of("500 오류", FakeKakao.respondUnlink(500, "{\"code\":-1}")),
                Named.of("응답 없음", exchange -> FakeKakao.sleep(5_000)),
                Named.of("연결 끊김", exchange -> exchange.close()));
    }

    @ParameterizedTest
    @MethodSource("kakaoFailures")
    @DisplayName("카카오가 실패해도 200에 false이고 재시도 대상 1건이 남으며, 다시 가입하면 사라진다")
    void withdraw_kakaoFails_leavesTaskUntilRejoin(
            FakeKakao.UnlinkHandler failure, CapturedOutput output) throws Exception {
        String accessToken = read(signUp(), "$.accessToken");
        KAKAO.onUnlink(failure);

        withdraw(accessToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isAppleUnlinkFailed").value(false));

        assertThat(count("users")).isZero();
        assertThat(count("social_unlink_tasks")).isEqualTo(1);
        assertThat(output.getAll()).doesNotContain(ADMIN_KEY).doesNotContain(KAKAO_USER_ID);
        signUp().andExpect(status().isCreated());
        assertThat(count("social_unlink_tasks")).isZero();
    }

    @Test
    @DisplayName("카카오 응답을 기다리는 동안 DB 커넥션을 잡고 있지 않는다")
    void withdraw_whileCallingKakao_holdsNoConnection() throws Exception {
        String accessToken = read(signUp(), "$.accessToken");
        HikariDataSource pool = dataSource.unwrap(HikariDataSource.class);
        AtomicInteger activeConnections = new AtomicInteger(-1);
        KAKAO.onUnlink(
                exchange -> {
                    activeConnections.set(pool.getHikariPoolMXBean().getActiveConnections());
                    FakeKakao.respondUnlink(200, "{\"id\":5550001234}").handle(exchange);
                });

        withdraw(accessToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isAppleUnlinkFailed").value(false));

        assertThat(activeConnections).hasValue(0);
    }

    @Test
    @DisplayName("Swagger 문서에 선택 헤더와 200 응답 필드 설명, 인증 오류가 있고, 인증이 필요한 API로 표시된다")
    void withdraw_documented() throws Exception {
        String operation = "$.paths['/api/v1/users/me'].delete";
        String schema = "$.components.schemas.WithdrawalResponse";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(operation + ".summary").value("회원 탈퇴"))
                .andExpect(jsonPath(operation + ".parameters.length()").value(1))
                .andExpect(
                        jsonPath(operation + ".parameters[0].name")
                                .value("Apple-Authorization-Code"))
                .andExpect(jsonPath(operation + ".parameters[0].in").value("header"))
                // OpenAPI에서 required가 없으면 선택이다
                .andExpect(jsonPath(operation + ".parameters[0].required").doesNotExist())
                .andExpect(jsonPath(operation + ".parameters[0].description").isNotEmpty())
                .andExpect(
                        jsonPath(operation + ".responses['200'].content..['$ref']")
                                .value("#/components/schemas/WithdrawalResponse"))
                .andExpect(jsonPath(operation + ".responses['204']").doesNotExist())
                .andExpect(jsonPath(schema + ".properties.length()").value(1))
                .andExpect(
                        jsonPath(schema + ".properties.isAppleUnlinkFailed.type").value("boolean"))
                .andExpect(
                        jsonPath(schema + ".properties.isAppleUnlinkFailed.description")
                                .isNotEmpty())
                .andExpect(jsonPath(operation + ".responses['401']").exists());
    }

    private ResultActions withdraw(String accessToken) throws Exception {
        return mockMvc.perform(
                delete("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    private ResultActions login() throws Exception {
        return postJson(
                "/api/v1/auth/social/login",
                """
                {"provider": "KAKAO", "idToken": "%s", "nonce": "nonce"}
                """
                        .formatted(KAKAO.idToken(KAKAO_USER_ID, "nonce")));
    }

    private ResultActions signUp() throws Exception {
        return postJson(
                "/api/v1/auth/signup",
                """
                {"signupToken": "%s", "agreements": [
                  {"type": "SERVICE", "version": "1"},
                  {"type": "AGE_OVER_14", "version": "1"}]}
                """
                        .formatted(read(login(), "$.signupToken")));
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String read(ResultActions response, String path) throws Exception {
        return JsonPath.read(response.andReturn().getResponse().getContentAsString(), path);
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
