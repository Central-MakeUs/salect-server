package com.salect.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.service.AccessTokenIssuer;
import java.time.Clock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** 내부 경로는 그 경로의 토큰으로만, 앱 API는 Access Token으로만 열리는지 실제 필터 체인에서 확인한다. */
@WebMvcTest(InternalSecurityTest.InternalTestController.class)
@Import({
    InternalSecurityTest.InternalTestController.class,
    SecurityConfig.class,
    InternalSecurityConfig.class,
    RestAuthEntryPoint.class,
    RestAccessDeniedHandler.class
})
@TestPropertySource(
        properties = {
            "salect.job.token=" + InternalSecurityTest.JOB_TOKEN,
            "salect.admin.token=" + InternalSecurityTest.ADMIN_TOKEN
        })
@ExtendWith(OutputCaptureExtension.class)
class InternalSecurityTest {

    static final String JOB_TOKEN = "test-job-token";
    static final String ADMIN_TOKEN = "test-admin-token";
    private static final String HEADER = "X-Job-Token";
    private static final String ADMIN_HEADER = "X-Admin-Token";
    private static final String INTERNAL_PATH = "/internal/jobs/test";
    private static final String ADMIN_PATH = "/internal/admin/test";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;

    @Test
    @DisplayName("작업 토큰이 맞으면 내부 경로를 처리한다")
    void internal_validToken_isProcessed() throws Exception {
        mockMvc.perform(post(INTERNAL_PATH).header(HEADER, JOB_TOKEN)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("작업 토큰이 없으면 401(A001)이다")
    void internal_withoutToken_returnsA001() throws Exception {
        assertA001(mockMvc.perform(post(INTERNAL_PATH)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "wrong", "test-job-toke", "test-job-token2", "TEST-JOB-TOKEN"})
    @DisplayName("작업 토큰이 틀리면 401(A001)이다")
    void internal_wrongToken_returnsA001(String token) throws Exception {
        assertA001(mockMvc.perform(post(INTERNAL_PATH).header(HEADER, token)));
    }

    @Test
    @DisplayName("허용되지 않는 문자가 든 토큰도 401(A001)이고, 값을 로그에 남기지 않는다")
    void internal_rejectedHeader_returnsA001(CapturedOutput output) throws Exception {
        assertA001(mockMvc.perform(post(INTERNAL_PATH).header(HEADER, "leaked-value\u0095")));

        assertThat(output.getAll()).doesNotContain("leaked-value");
    }

    @Test
    @DisplayName("앱의 Access Token으로는 내부 경로를 부를 수 없다")
    void internal_accessToken_returnsA001() throws Exception {
        assertA001(
                mockMvc.perform(
                        post(INTERNAL_PATH).header(HttpHeaders.AUTHORIZATION, accessToken())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/internal", "/internal/unknown", "/internal/jobs/unknown"})
    @DisplayName("없는 내부 경로도 작업 토큰이 없으면 401(A001)이다")
    void internal_unknownPathWithoutToken_returnsA001(String path) throws Exception {
        assertA001(mockMvc.perform(get(path)));
    }

    @Test
    @DisplayName("관리 토큰이 맞으면 관리 경로를 처리한다")
    void admin_validToken_isProcessed() throws Exception {
        mockMvc.perform(post(ADMIN_PATH).header(ADMIN_HEADER, ADMIN_TOKEN))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "wrong", "test-admin-toke", "test-admin-token2", JOB_TOKEN})
    @DisplayName("관리 토큰이 틀리면 401(A001)이다")
    void admin_wrongToken_returnsA001(String token) throws Exception {
        assertA001(mockMvc.perform(post(ADMIN_PATH).header(ADMIN_HEADER, token)));
    }

    @Test
    @DisplayName("허용되지 않는 문자가 든 관리 토큰도 401(A001)이고, 값을 로그에 남기지 않는다")
    void admin_rejectedHeader_returnsA001(CapturedOutput output) throws Exception {
        assertA001(mockMvc.perform(post(ADMIN_PATH).header(ADMIN_HEADER, "leaked-value\u0095")));

        assertThat(output.getAll()).doesNotContain("leaked-value");
    }

    @Test
    @DisplayName("작업 토큰과 관리 토큰은 서로의 경로를 열지 못한다")
    void internal_otherToken_returnsA001() throws Exception {
        assertA001(mockMvc.perform(post(ADMIN_PATH).header(HEADER, JOB_TOKEN)));
        assertA001(mockMvc.perform(post(ADMIN_PATH).header(HEADER, ADMIN_TOKEN)));
        assertA001(mockMvc.perform(post(INTERNAL_PATH).header(ADMIN_HEADER, ADMIN_TOKEN)));
        assertA001(mockMvc.perform(post(INTERNAL_PATH).header(HEADER, ADMIN_TOKEN)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/internal", "/internal/unknown", "/internal/administrator"})
    @DisplayName("정해 둔 경로가 아니면 두 토큰이 모두 맞아도 401(A001)이다")
    void internal_unknownPathWithTokens_returnsA001(String path) throws Exception {
        assertA001(
                mockMvc.perform(
                        post(path).header(HEADER, JOB_TOKEN).header(ADMIN_HEADER, ADMIN_TOKEN)));
    }

    @Test
    @DisplayName("관리 토큰으로는 앱 API를 부를 수 없다")
    void appApi_adminToken_returnsA001() throws Exception {
        assertA001(mockMvc.perform(get("/api/v1/test").header(ADMIN_HEADER, ADMIN_TOKEN)));
    }

    @Test
    @DisplayName("작업 토큰으로는 앱 API를 부를 수 없다")
    void appApi_jobToken_returnsA001() throws Exception {
        assertA001(mockMvc.perform(get("/api/v1/test").header(HEADER, JOB_TOKEN)));
    }

    @Test
    @DisplayName("앱 API는 그대로 Access Token으로 부른다")
    void appApi_accessToken_isProcessed() throws Exception {
        mockMvc.perform(get("/api/v1/test").header(HttpHeaders.AUTHORIZATION, accessToken()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("설정을 문자열로 바꿔도 토큰이 보이지 않는다")
    void properties_toString_masksToken() {
        assertThat(new JobTokenProperties(JOB_TOKEN).toString()).doesNotContain(JOB_TOKEN);
        assertThat(new AdminTokenProperties(ADMIN_TOKEN).toString()).doesNotContain(ADMIN_TOKEN);
    }

    @Nested
    @TestPropertySource(properties = {"salect.job.token=", "salect.admin.token="})
    class TokenNotConfigured {

        @Test
        @DisplayName("작업 토큰을 설정하지 않았으면 헤더가 없을 때 401(A001)이다")
        void internal_withoutHeader_returnsA001() throws Exception {
            assertA001(mockMvc.perform(post(INTERNAL_PATH)));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "null", JOB_TOKEN})
        @DisplayName("작업 토큰을 설정하지 않았으면 빈 헤더를 포함해 모두 401(A001)이다")
        void internal_anyHeader_returnsA001(String token) throws Exception {
            assertA001(mockMvc.perform(post(INTERNAL_PATH).header(HEADER, token)));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "null", ADMIN_TOKEN})
        @DisplayName("관리 토큰을 설정하지 않았으면 빈 헤더를 포함해 모두 401(A001)이다")
        void admin_anyHeader_returnsA001(String token) throws Exception {
            assertA001(mockMvc.perform(post(ADMIN_PATH)));
            assertA001(mockMvc.perform(post(ADMIN_PATH).header(ADMIN_HEADER, token)));
        }
    }

    private static void assertA001(ResultActions response) throws Exception {
        response.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("A001"));
    }

    private String accessToken() {
        return "Bearer " + new AccessTokenIssuer(jwtEncoder, Clock.systemUTC()).issue(42L).value();
    }

    @RestController
    static class InternalTestController {

        @PostMapping("/internal/jobs/test")
        void internal() {}

        @PostMapping("/internal/admin/test")
        void admin() {}

        @PostMapping({"/internal", "/internal/unknown", "/internal/administrator"})
        void unknown() {}

        @GetMapping("/api/v1/test")
        void app() {}
    }
}
