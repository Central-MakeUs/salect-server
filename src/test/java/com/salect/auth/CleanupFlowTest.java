package com.salect.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.TestcontainersConfiguration;
import com.salect.support.Concurrently;
import com.salect.support.FakeKakao;
import com.zaxxer.hikari.HikariDataSource;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 예약 정리 작업을 HTTP 요청부터 가짜 카카오 호출, 실제 PostgreSQL까지 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, signup_tickets, social_unlink_tasks restart identity cascade")
@ExtendWith(OutputCaptureExtension.class)
class CleanupFlowTest {

    private static final FakeKakao KAKAO = new FakeKakao();
    private static final String ADMIN_KEY = "test-admin-key";
    private static final String JOB_TOKEN = "test-job-token";
    private static final String KAKAO_USER_ID = "5550001234";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DataSource dataSource;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("salect.job.token", () -> JOB_TOKEN);
        registry.add("salect.kakao.unlink.admin-key", () -> ADMIN_KEY);
        registry.add("salect.kakao.unlink.uri", KAKAO::unlinkUri);
    }

    @BeforeEach
    void setUp() {
        KAKAO.clearUnlinkRequests();
        KAKAO.onUnlink(FakeKakao.respondUnlink(200, "{\"id\":5550001234}"));
        insertExpiredRows();
    }

    @AfterAll
    static void tearDown() {
        KAKAO.close();
    }

    @Test
    @DisplayName("작업 토큰으로 부르면 연결을 끊고 만료된 행을 지운 뒤 본문 없이 204를 준다")
    void cleanup_validToken_cleansEverything(CapturedOutput output) throws Exception {
        cleanup().andExpect(status().isNoContent()).andExpect(content().string(""));

        assertThat(KAKAO.unlinkRequests()).hasSize(1);
        assertNothingLeft();
        assertThat(output.getAll())
                .doesNotContain(JOB_TOKEN)
                .doesNotContain(ADMIN_KEY)
                .doesNotContain(KAKAO_USER_ID);
    }

    @Test
    @DisplayName("이미 연결이 없다는 응답도 성공으로 보고 지운다")
    void cleanup_notConnected_removesTask() throws Exception {
        KAKAO.onUnlink(FakeKakao.respondUnlink(400, "{\"code\":-101}"));

        cleanup().andExpect(status().isNoContent());

        assertThat(count("social_unlink_tasks")).isZero();
    }

    @Test
    @DisplayName("카카오가 거절해도 204이고, 대상은 다음 날을 위해 남는다")
    void cleanup_kakaoRejects_keepsTask() throws Exception {
        KAKAO.onUnlink(FakeKakao.respondUnlink(500, "{\"code\":-1}"));

        cleanup().andExpect(status().isNoContent());

        assertThat(count("social_unlink_tasks")).isEqualTo(1);
        assertThat(count("signup_tickets")).isZero();
        assertThat(count("refresh_tokens")).isZero();
    }

    @Test
    @DisplayName("한 작업이 DB 오류로 실패하면 나머지는 처리하고 500(C999)을 준다")
    void cleanup_oneJobFails_returnsC999AfterOthers() throws Exception {
        jdbc.execute("alter table signup_tickets rename to signup_tickets_hidden");
        jdbc.update("delete from social_unlink_tasks");
        try {
            cleanup()
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("C999"));

            assertThat(count("refresh_tokens")).isZero();
        } finally {
            jdbc.execute("alter table signup_tickets_hidden rename to signup_tickets");
        }
    }

    @Test
    @DisplayName("두 번 겹쳐 실행해도 둘 다 204다")
    void cleanup_twiceAtOnce_bothSucceed() throws Exception {
        List<Object> statuses = Concurrently.run(this::cleanupStatus, this::cleanupStatus);

        assertThat(statuses).containsOnly(204);
        assertNothingLeft();
    }

    @Test
    @DisplayName("카카오 응답을 기다리는 동안 DB 커넥션을 잡고 있지 않는다")
    void cleanup_whileCallingKakao_holdsNoConnection() throws Exception {
        HikariDataSource pool = dataSource.unwrap(HikariDataSource.class);
        AtomicInteger activeConnections = new AtomicInteger(-1);
        KAKAO.onUnlink(
                exchange -> {
                    activeConnections.set(pool.getHikariPoolMXBean().getActiveConnections());
                    FakeKakao.respondUnlink(200, "{\"id\":5550001234}").handle(exchange);
                });

        cleanup().andExpect(status().isNoContent());

        assertThat(activeConnections).hasValue(0);
    }

    @Test
    @DisplayName("작업 토큰이 없으면 401(A001)이고 아무것도 지우지 않는다")
    void cleanup_withoutToken_doesNothing() throws Exception {
        mockMvc.perform(post("/internal/jobs/cleanup"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));

        assertThat(KAKAO.unlinkRequests()).isEmpty();
        assertThat(count("refresh_tokens")).isEqualTo(1);
    }

    @Test
    @DisplayName("내부 API는 Swagger 문서에 나오지 않는다")
    void cleanup_isNotDocumented() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("/api/v1/auth/refresh")))
                .andExpect(content().string(not(containsString("internal/"))));
    }

    private ResultActions cleanup() throws Exception {
        return mockMvc.perform(post("/internal/jobs/cleanup").header("X-Job-Token", JOB_TOKEN));
    }

    private Object cleanupStatus() throws Exception {
        return cleanup().andReturn().getResponse().getStatus();
    }

    private void insertExpiredRows() {
        jdbc.update(
                "insert into social_unlink_tasks (provider, provider_user_id, created_at)"
                        + " values ('KAKAO', ?, now())",
                KAKAO_USER_ID);
        jdbc.update(
                "insert into signup_tickets"
                        + " (token_hash, provider, provider_user_id, expires_at, created_at)"
                        + " values ('hash', 'KAKAO', ?, now() - interval '1 day', now())",
                KAKAO_USER_ID);
        jdbc.update(
                "with u as (insert into users (created_at, updated_at) values (now(), now())"
                        + " returning id)"
                        + " insert into refresh_tokens"
                        + " (user_id, family_id, token_hash, expires_at, created_at)"
                        + " select id, gen_random_uuid(), 'hash', now() - interval '1 day', now()"
                        + " from u");
    }

    private void assertNothingLeft() {
        assertThat(List.of("social_unlink_tasks", "signup_tickets", "refresh_tokens"))
                .allSatisfy(table -> assertThat(count(table)).as(table).isZero());
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
