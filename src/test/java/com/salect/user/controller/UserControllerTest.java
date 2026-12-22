package com.salect.user.controller;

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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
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

        then(withdrawalService).should().withdraw(42L);
    }

    @Test
    @DisplayName("Access Token 없이 탈퇴하면 401(A001)이다")
    void withdraw_withoutAuth_returnsUnauthorized() throws Exception {
        mockMvc.perform(delete("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));

        then(withdrawalService).should(never()).withdraw(any());
    }

    @Test
    @DisplayName("만료된 Access Token으로 탈퇴하면 401(A003)이다")
    void withdraw_expiredToken_returnsExpired() throws Exception {
        mockMvc.perform(withdrawWith(Clock.offset(Clock.systemUTC(), Duration.ofHours(-1))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A003"));

        then(withdrawalService).should(never()).withdraw(any());
    }

    private MockHttpServletRequestBuilder withdrawWith(Clock clock) {
        String accessToken = new AccessTokenIssuer(jwtEncoder, clock).issue(42L).value();
        return delete("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }
}
