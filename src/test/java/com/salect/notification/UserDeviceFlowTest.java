package com.salect.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 데모 회원이 기기를 등록하고 알림을 끄고 로그아웃·탈퇴하는 흐름을 HTTP 요청부터 실제 PostgreSQL까지 이어서 확인한다. */
@SpringBootTest(
        properties = {
            "salect.demo-login.enabled=true",
            "salect.demo-login.id=test-reviewer",
            "salect.demo-login.password=" + UserDeviceFlowTest.DEMO_PASSWORD,
            "salect.demo-login.items=[{\"brand\": \"브랜드\", \"name\": \"니트\","
                    + " \"category\": \"TOP\", \"salePrice\": 10000}]"
        })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, products restart identity cascade")
class UserDeviceFlowTest {

    static final String DEMO_PASSWORD = "test-only-password-0123456789";

    private static final String ME = "/api/v1/users/me";
    private static final String DEVICES = ME + "/devices";
    private static final String NOTIFICATION_SETTINGS = ME + "/notification-settings";

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("로그아웃할 때 보낸 기기만 지워지고, 탈퇴하면 남은 기기도 지워진다")
    void devices_registerLogoutWithdraw() throws Exception {
        String login = demoLogin();
        String token = JsonPath.read(login, "$.accessToken");
        String refreshToken = JsonPath.read(login, "$.refreshToken");
        call(json(put(DEVICES), "{\"fid\": \"phone\"}"), token).andExpect(status().isNoContent());
        call(json(put(DEVICES), "{\"fid\": \"tablet\"}"), token).andExpect(status().isNoContent());

        call(
                        json(
                                post("/api/v1/auth/logout"),
                                "{\"refreshToken\": \"%s\", \"fid\": \"phone\"}"
                                        .formatted(refreshToken)),
                        token)
                .andExpect(status().isNoContent());

        assertThat(fids()).containsExactly("tablet");
        assertThat(jdbc.queryForObject("select count(*) from refresh_tokens", Integer.class))
                .isZero();

        call(delete(ME), token).andExpect(status().isOk());

        assertThat(fids()).isEmpty();
        call(json(put(DEVICES), "{\"fid\": \"phone\"}"), token)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    @Test
    @DisplayName("알림을 끄면 내 정보에 그대로 나온다")
    void notificationSettings_changed_areInMe() throws Exception {
        String token = JsonPath.read(demoLogin(), "$.accessToken");

        call(
                        json(
                                put(NOTIFICATION_SETTINGS),
                                "{\"recombination\": false, \"couponDeadline\": true}"),
                        token)
                .andExpect(status().isOk());

        call(get(ME), token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notificationSettings.recombination").value(false))
                .andExpect(jsonPath("$.notificationSettings.couponDeadline").value(true));
    }

    @Test
    @DisplayName("Swagger 문서에서 기기 등록의 fid만 필수이고, 로그아웃의 fid는 선택이다")
    void devices_documented() throws Exception {
        String register = "$.paths['%s'].put".formatted(DEVICES);
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(register + ".summary").isNotEmpty())
                .andExpect(jsonPath(register + ".parameters").doesNotExist())
                .andExpect(jsonPath(register + ".responses['204']").exists())
                .andExpect(jsonPath(register + ".responses['400']").exists())
                .andExpect(jsonPath(register + ".responses['401']").exists())
                .andExpect(
                        jsonPath("$.components.schemas.DeviceRegisterRequest.required[0]")
                                .value("fid"))
                .andExpect(
                        jsonPath("$.components.schemas.LogoutRequest.required.length()").value(1))
                .andExpect(
                        jsonPath("$.components.schemas.LogoutRequest.required[0]")
                                .value("refreshToken"));
    }

    private String demoLogin() throws Exception {
        return mockMvc.perform(
                        json(
                                post("/api/v1/auth/demo/login"),
                                "{\"loginId\": \"test-reviewer\", \"password\": \"%s\"}"
                                        .formatted(DEMO_PASSWORD)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private List<String> fids() {
        return jdbc.queryForList("select fid from user_devices order by fid", String.class);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token)
            throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private static MockHttpServletRequestBuilder json(
            MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
