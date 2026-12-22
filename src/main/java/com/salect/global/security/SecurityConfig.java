package com.salect.global.security;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * 보안 필터 체인 설정.
 *
 * <p>클라이언트가 iOS·Android 네이티브 앱이라 쿠키 세션 대신 Authorization 헤더 토큰을 쓴다. 그래서 stateless로 두고 CSRF·폼 로그인을
 * 끄며, 브라우저가 아니므로 CORS도 두지 않는다.
 *
 * <p>기본은 "전부 인증 필요"다. 공개 경로는 감사하기 쉽게 이 클래스 한 곳에서만 연다.
 */
@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String[] PUBLIC_PATHS = {"/actuator/health", "/error"};
    private static final String[] SWAGGER_PATHS = {
        "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**"
    };

    private final AuthenticationEntryPoint authenticationEntryPoint;
    private final AccessDeniedHandler accessDeniedHandler;

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http, @Value("${springdoc.api-docs.enabled:true}") boolean swaggerEnabled)
            throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(
                        auth -> {
                            auth.requestMatchers(PUBLIC_PATHS).permitAll();
                            // Swagger가 켜진 환경(local·dev)에서만 문서 경로를 연다
                            if (swaggerEnabled) {
                                auth.requestMatchers(SWAGGER_PATHS).permitAll();
                            }
                            auth.anyRequest().authenticated();
                        })
                .exceptionHandling(
                        e ->
                                e.authenticationEntryPoint(authenticationEntryPoint) // 401 → A001
                                        .accessDeniedHandler(accessDeniedHandler)); // 403 → A002
        return http.build();
    }
}
