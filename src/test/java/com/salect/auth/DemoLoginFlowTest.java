package com.salect.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import java.time.Instant;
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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 데모 계정으로 로그인해 위시리스트를 쓰고 탈퇴한 뒤 다시 로그인하기까지를 HTTP로 이어서 확인한다. */
@SpringBootTest(
        properties = {
            "salect.demo-login.enabled=true",
            "salect.demo-login.id=test-reviewer",
            "salect.demo-login.password=" + DemoLoginFlowTest.PASSWORD,
            "salect.demo-login.items=[{\"brand\": \"브랜드\", \"name\": \"니트\","
                    + " \"category\": \"TOP\", \"salePrice\": 10000}]"
        })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, products restart identity cascade")
@ExtendWith(OutputCaptureExtension.class)
class DemoLoginFlowTest {

    static final String PASSWORD = "test-only-password-0123456789";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("update demo_login_lock set failed_count = 0, locked_until = null");
    }

    @Test
    @DisplayName("로그인, 목록, 가격 기록, 담기, 수정, 확인, 재발급, 로그아웃이 모두 된다")
    void demoUser_usesEveryFeature() throws Exception {
        ResultActions loggedIn = login("test-reviewer", PASSWORD).andExpect(status().isOk());
        String token = read(loggedIn, "$.accessToken");

        Integer itemId =
                JsonPath.read(
                        body(
                                call(get("/api/v1/wishlist-items"), token)
                                        .andExpect(status().isOk())
                                        .andExpect(jsonPath("$.items.length()").value(1))
                                        .andExpect(jsonPath("$.items[0].name").value("니트"))),
                        "$.items[0].id");
        call(get("/api/v1/wishlist-items/{itemId}/price-records", itemId), token)
                .andExpect(status().isOk());
        call(
                        json(
                                post("/api/v1/wishlist-items"),
                                """
                                {"items": [{"brand": "브랜드", "name": "셔츠", "salePrice": 30000,
                                 "capturedAt": "%s"}]}
                                """
                                        .formatted(Instant.now())),
                        token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].status").value("ADDED"));
        call(json(patch("/api/v1/wishlist-items/{itemId}", itemId), "{\"isMustBuy\": true}"), token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isMustBuy").value(true));
        assertThat(count("price_records")).isZero();

        ResultActions refreshed =
                mockMvc.perform(
                                json(
                                        post("/api/v1/auth/refresh"),
                                        refreshTokenBody(read(loggedIn, "$.refreshToken"))))
                        .andExpect(status().isOk());
        call(
                        json(
                                post("/api/v1/auth/logout"),
                                refreshTokenBody(read(refreshed, "$.refreshToken"))),
                        read(refreshed, "$.accessToken"))
                .andExpect(status().isNoContent());
        assertThat(count("refresh_tokens")).isZero();
    }

    @Test
    @DisplayName("탈퇴하면 기존 토큰이 거부되고, 다시 로그인하면 새 회원에게 예시 상품이 담겨 있다")
    void demoUser_withdrawsAndLogsInAgain() throws Exception {
        ResultActions loggedIn = login("test-reviewer", PASSWORD);
        String oldToken = read(loggedIn, "$.accessToken");

        call(delete("/api/v1/users/me"), oldToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isAppleUnlinkFailed").value(false));

        mockMvc.perform(
                        json(
                                post("/api/v1/auth/refresh"),
                                refreshTokenBody(read(loggedIn, "$.refreshToken"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A004"));
        call(get("/api/v1/wishlist-items"), oldToken).andExpect(jsonPath("$.items").isEmpty());

        String newToken = read(login("test-reviewer", PASSWORD), "$.accessToken");
        call(get("/api/v1/wishlist-items"), newToken)
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    @DisplayName("틀린 아이디와 틀린 비밀번호의 응답은 같고, 비밀번호는 로그에 남지 않는다")
    void login_wrongIdOrPassword_returnsSameResponse(CapturedOutput output) throws Exception {
        String wrongPassword = "Zq7Zq7Zq7Zq7";

        String byId = body(login("someone", PASSWORD).andExpect(status().isUnauthorized()));
        String byPassword =
                body(login("test-reviewer", wrongPassword).andExpect(status().isUnauthorized()));

        assertThat(byId).isEqualTo(byPassword).contains("A008");
        assertThat(output.getAll()).doesNotContain(PASSWORD).doesNotContain(wrongPassword);
    }

    private ResultActions login(String loginId, String password) throws Exception {
        return mockMvc.perform(
                json(
                        post("/api/v1/auth/demo/login"),
                        "{\"loginId\": \"%s\", \"password\": \"%s\"}"
                                .formatted(loginId, password)));
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token)
            throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private static MockHttpServletRequestBuilder json(
            MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String refreshTokenBody(String refreshToken) {
        return "{\"refreshToken\": \"%s\"}".formatted(refreshToken);
    }

    private static String body(ResultActions response) throws Exception {
        return response.andReturn().getResponse().getContentAsString();
    }

    private static String read(ResultActions response, String path) throws Exception {
        return JsonPath.read(body(response), path);
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
