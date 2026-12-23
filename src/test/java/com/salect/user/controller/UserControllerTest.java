package com.salect.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.service.AccessTokenIssuer;
import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import com.salect.user.dto.WithdrawalResponse;
import com.salect.user.service.WithdrawalService;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
@ExtendWith(OutputCaptureExtension.class)
class UserControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @MockitoBean private WithdrawalService withdrawalService;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("탈퇴는 인증된 회원 번호로 처리하고, 200과 isAppleUnlinkFailed 하나만 담은 본문을 준다")
    void withdraw_authenticated_returnsAppleUnlinkResult(boolean isAppleUnlinkFailed)
            throws Exception {
        given(withdrawalService.withdraw(42L, null))
                .willReturn(new WithdrawalResponse(isAppleUnlinkFailed));

        mockMvc.perform(withdrawWith(Clock.systemUTC()))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        "{\"isAppleUnlinkFailed\": %s}"
                                                .formatted(isAppleUnlinkFailed),
                                        JsonCompareMode.STRICT));

        then(withdrawalService).should().withdraw(42L, null);
    }

    @Test
    @DisplayName("Apple-Authorization-Code 헤더가 있으면 탈퇴에 넘긴다")
    void withdraw_withAppleCode_passesCode() throws Exception {
        mockMvc.perform(
                        withdrawWith(Clock.systemUTC())
                                .header("Apple-Authorization-Code", "c0a1b2.0.code"))
                .andExpect(status().isOk());

        then(withdrawalService).should().withdraw(42L, "c0a1b2.0.code");
    }

    @Test
    @DisplayName("헤더에 허용되지 않는 문자가 있으면 코드가 없는 것으로 보고 탈퇴시키며, 값을 로그에 남기지 않는다")
    void withdraw_withRejectedAppleCode_proceedsWithoutCode(CapturedOutput output)
            throws Exception {
        mockMvc.perform(
                        withdrawWith(Clock.systemUTC())
                                .header("Apple-Authorization-Code", "secret-code\u0095"))
                .andExpect(status().isOk());

        then(withdrawalService).should().withdraw(42L, null);
        assertThat(output.getAll()).doesNotContain("secret-code");
    }

    @Test
    @DisplayName("Access Token 없이 탈퇴하면 401(A001)이다")
    void withdraw_withoutAuth_returnsUnauthorized() throws Exception {
        mockMvc.perform(delete("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));

        then(withdrawalService).should(never()).withdraw(any(), any());
    }

    @Test
    @DisplayName("만료된 Access Token으로 탈퇴하면 401(A003)이다")
    void withdraw_expiredToken_returnsExpired() throws Exception {
        mockMvc.perform(withdrawWith(Clock.offset(Clock.systemUTC(), Duration.ofHours(-1))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A003"));

        then(withdrawalService).should(never()).withdraw(any(), any());
    }

    private MockHttpServletRequestBuilder withdrawWith(Clock clock) {
        String accessToken = new AccessTokenIssuer(jwtEncoder, clock).issue(42L).value();
        return delete("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }
}
