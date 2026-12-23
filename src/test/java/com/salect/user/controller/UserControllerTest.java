package com.salect.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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
import com.salect.user.service.WithdrawalService;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
@ExtendWith(OutputCaptureExtension.class)
class UserControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @MockitoBean private WithdrawalService withdrawalService;

    @Test
    @DisplayName("탈퇴는 인증된 회원 번호로 처리하고 본문 없이 204를 준다")
    void withdraw_authenticated_returnsNoContent() throws Exception {
        mockMvc.perform(withdrawWith(Clock.systemUTC()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        then(withdrawalService).should().withdraw(42L, null);
    }

    @Test
    @DisplayName("Apple-Authorization-Code 헤더가 있으면 탈퇴에 넘긴다")
    void withdraw_withAppleCode_passesCode() throws Exception {
        mockMvc.perform(
                        withdrawWith(Clock.systemUTC())
                                .header("Apple-Authorization-Code", "c0a1b2.0.code"))
                .andExpect(status().isNoContent());

        then(withdrawalService).should().withdraw(42L, "c0a1b2.0.code");
    }

    @Test
    @DisplayName("헤더에 허용되지 않는 문자가 있으면 코드가 없는 것으로 보고 탈퇴시키며, 값을 로그에 남기지 않는다")
    void withdraw_withRejectedAppleCode_proceedsWithoutCode(CapturedOutput output)
            throws Exception {
        mockMvc.perform(
                        withdrawWith(Clock.systemUTC())
                                .header("Apple-Authorization-Code", "secret-code\u0095"))
                .andExpect(status().isNoContent());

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
