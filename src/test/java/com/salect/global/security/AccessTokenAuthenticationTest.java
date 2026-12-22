package com.salect.global.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.service.AccessTokenIssuer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Authorization 헤더의 Access Token이 실제 필터 체인에서 어떻게 처리되는지 확인한다. */
@WebMvcTest(AccessTokenAuthenticationTest.TokenTestController.class)
@Import({
    AccessTokenAuthenticationTest.TokenTestController.class,
    SecurityConfig.class,
    RestAuthEntryPoint.class,
    RestAccessDeniedHandler.class
})
class AccessTokenAuthenticationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;

    @Test
    @DisplayName("유효한 토큰이면 컨트롤러가 회원 번호를 인증 주체로 받는다")
    void request_validToken_injectsUserId() throws Exception {
        mockMvc.perform(get("/test/me").header(HttpHeaders.AUTHORIZATION, bearer(Instant.now())))
                .andExpect(status().isOk())
                .andExpect(content().string("42"));
    }

    @Test
    @DisplayName("만료된 토큰은 401(A003)을 준다")
    void request_expiredToken_returnsA003() throws Exception {
        mockMvc.perform(get("/test/me").header(HttpHeaders.AUTHORIZATION, expiredBearer()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A003"))
                .andExpect(jsonPath("$.instance").value("/test/me"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Bearer not-a-jwt", "Bearer ###", "Bearer "})
    @DisplayName("형식이 잘못된 토큰은 401(A001)을 준다")
    void request_malformedToken_returnsA001(String header) throws Exception {
        mockMvc.perform(get("/test/me").header(HttpHeaders.AUTHORIZATION, header))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    @Test
    @DisplayName("만료됐더라도 서명이 틀린 토큰은 A003이 아니라 A001이다")
    void request_expiredTokenWithBadSignature_returnsA001() throws Exception {
        String token = expiredBearer();
        String tampered = token.substring(0, token.lastIndexOf('.') + 1) + "AAAA";
        mockMvc.perform(get("/test/me").header(HttpHeaders.AUTHORIZATION, tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    @Test
    @DisplayName("공개 API는 만료된 토큰이 헤더에 붙어 와도 처리한다 (재발급이 막히지 않는다)")
    void publicApi_withExpiredToken_isProcessed() throws Exception {
        mockMvc.perform(
                        post("/api/v1/auth/refresh")
                                .header(HttpHeaders.AUTHORIZATION, expiredBearer()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("로그아웃은 공개 API가 아니다")
    void logout_withoutToken_returnsA001() throws Exception {
        mockMvc.perform(post("/api/v1/auth/logout"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    private String expiredBearer() {
        return bearer(Instant.now().minus(Duration.ofHours(1)));
    }

    private String bearer(Instant issuedAt) {
        Clock clock = Clock.fixed(issuedAt, ZoneOffset.UTC);
        return "Bearer " + new AccessTokenIssuer(jwtEncoder, clock).issue(42L).value();
    }

    @RestController
    static class TokenTestController {

        @GetMapping("/test/me")
        Long me(@AuthenticationPrincipal Long userId) {
            return userId;
        }

        @PostMapping("/api/v1/auth/refresh")
        void refresh() {}

        @PostMapping("/api/v1/auth/logout")
        void logout() {}
    }
}
