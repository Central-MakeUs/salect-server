package com.salect.notification.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.service.AccessTokenIssuer;
import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import com.salect.notification.dto.DeviceRegisterRequest;
import com.salect.notification.service.UserDeviceService;
import java.time.Clock;
import java.time.Duration;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(UserDeviceController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
@ExtendWith(OutputCaptureExtension.class)
class UserDeviceControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @MockitoBean private UserDeviceService userDeviceService;

    static Stream<String> validFids() {
        return Stream.of("a", "cIe-9_AZ09abcdefghijkl", "f".repeat(200));
    }

    @ParameterizedTest
    @MethodSource("validFids")
    @DisplayName("기기는 인증된 회원 번호로 등록하고 본문 없이 204를 준다")
    void registerDevice_valid_returnsNoContent(String fid) throws Exception {
        mockMvc.perform(authenticated(body("\"%s\"".formatted(fid)), Clock.systemUTC()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        then(userDeviceService).should().register(42L, fid);
    }

    static Stream<String> invalidBodies() {
        return Stream.concat(
                Stream.of(
                                "null",
                                "\"\"",
                                "\" \"",
                                "\"a b\"",
                                "\"a:b\"",
                                "\"a\\n\"",
                                "\"a\\u0000\"",
                                "\"한글\"",
                                "\"" + "f".repeat(201) + "\"",
                                "123",
                                "1.5",
                                "true",
                                "[\"phone\"]",
                                "{}")
                        .map(UserDeviceControllerTest::body),
                Stream.of("{}", "null", "{\"fid\": ", ""));
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    @DisplayName("fid가 없거나 형식이 틀리면 400(C001)이고 등록하지 않는다")
    void registerDevice_invalid_returnsBadRequest(String body) throws Exception {
        mockMvc.perform(authenticated(body, Clock.systemUTC()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(userDeviceService).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"secret:fid\"", "[\"secret:fid\"]"})
    @DisplayName("거절한 fid는 응답과 로그에 나오지 않는다")
    void registerDevice_invalid_doesNotExposeFid(String fid, CapturedOutput output)
            throws Exception {
        String response =
                mockMvc.perform(authenticated(body(fid), Clock.systemUTC()))
                        .andExpect(status().isBadRequest())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertThat(response).doesNotContain("secret");
        assertThat(output.getAll()).doesNotContain("secret");
        assertThat(new DeviceRegisterRequest("secret-fid").toString()).doesNotContain("secret");
    }

    @Test
    @DisplayName("토큰이 없으면 401(A001), 만료됐으면 401(A003)이다")
    void registerDevice_withoutValidToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(request(body("\"phone\"")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
        mockMvc.perform(
                        authenticated(
                                body("\"phone\""),
                                Clock.offset(Clock.systemUTC(), Duration.ofHours(-1))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A003"));

        then(userDeviceService).shouldHaveNoInteractions();
    }

    private static String body(String fid) {
        return "{\"fid\": %s}".formatted(fid);
    }

    private MockHttpServletRequestBuilder authenticated(String body, Clock clock) {
        String accessToken = new AccessTokenIssuer(jwtEncoder, clock).issue(42L).value();
        return request(body).header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }

    private static MockHttpServletRequestBuilder request(String body) {
        return put("/api/v1/users/me/devices")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }
}
