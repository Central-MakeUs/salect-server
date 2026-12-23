package com.salect.global.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.firewall.RequestRejectedException;

/**
 * /internal/** 전용 보안 필터 체인. 경로마다 정해 둔 토큰이 맞는 요청만 받고, 정해 두지 않은 경로는 모두 거부한다.
 *
 * <p>앱 인증({@link SecurityConfig})과 섞이지 않게 체인을 나눠, Access Token으로는 내부 API를 부를 수 없다.
 */
@Configuration
@EnableConfigurationProperties({JobTokenProperties.class, AdminTokenProperties.class})
@RequiredArgsConstructor
public class InternalSecurityConfig {

    private static final String JOB_TOKEN_HEADER = "X-Job-Token";
    private static final String ADMIN_TOKEN_HEADER = "X-Admin-Token";

    private final AuthenticationEntryPoint authenticationEntryPoint;
    private final JobTokenProperties jobToken;
    private final AdminTokenProperties adminToken;

    // 모든 경로를 받는 앱 체인보다 먼저 확인해야 한다
    @Bean
    @Order(1)
    public SecurityFilterChain internalSecurityFilterChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/internal/**")
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(
                        auth ->
                                auth.requestMatchers("/internal/jobs/**")
                                        .access(hasToken(JOB_TOKEN_HEADER, jobToken::matches))
                                        .requestMatchers("/internal/admin/**")
                                        .access(hasToken(ADMIN_TOKEN_HEADER, adminToken::matches))
                                        .anyRequest()
                                        .denyAll())
                // 이 체인의 요청은 모두 익명이라 거부하면 403이 아니라 401(A001)이 된다
                .exceptionHandling(e -> e.authenticationEntryPoint(authenticationEntryPoint));
        return http.build();
    }

    private static AuthorizationManager<RequestAuthorizationContext> hasToken(
            String header, Predicate<String> matches) {
        return (authentication, context) ->
                new AuthorizationDecision(isMatched(context.getRequest(), header, matches));
    }

    private static boolean isMatched(
            HttpServletRequest request, String header, Predicate<String> matches) {
        try {
            return matches.test(request.getHeader(header));
        } catch (RequestRejectedException e) {
            // 허용되지 않는 문자가 있으면 보안 필터가 던진다. 메시지에 헤더 값이 들어 있어 남기지 않는다
            return false;
        }
    }
}
