package com.salect.global.security;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * 보안 필터 체인 설정.
 *
 * <p>클라이언트가 iOS·Android 네이티브 앱이라 쿠키 세션 대신 Authorization 헤더 토큰을 쓴다. 그래서 stateless로 두고 CSRF·폼 로그인을
 * 끄며, 브라우저가 아니므로 CORS도 두지 않는다.
 *
 * <p>기본은 "전부 인증 필요"다. 공개 경로는 감사하기 쉽게 이 클래스 한 곳에서만 연다.
 */
@Configuration
@Import(JwtConfig.class)
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String[] PUBLIC_PATHS = {"/actuator/health", "/error"};
    private static final RequestMatcher PUBLIC_API =
            new OrRequestMatcher(
                    publicApi(HttpMethod.GET, "/api/v1/terms"),
                    publicApi(HttpMethod.GET, "/api/v1/app-versions/{platform}"),
                    publicApi(HttpMethod.POST, "/api/v1/auth/social/login"),
                    publicApi(HttpMethod.POST, "/api/v1/auth/demo/login"),
                    publicApi(HttpMethod.POST, "/api/v1/auth/signup"),
                    publicApi(HttpMethod.POST, "/api/v1/auth/refresh"),
                    publicApi(HttpMethod.POST, "/api/v1/combinations/sample"));
    private static final String[] SWAGGER_PATHS = {
        "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**"
    };

    private final AuthenticationEntryPoint authenticationEntryPoint;
    private final AccessDeniedHandler accessDeniedHandler;

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtDecoder jwtDecoder,
            // HandlerExceptionResolver 빈이 여러 개라 MVC 것을 지정한다
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver,
            @Value("${springdoc.api-docs.enabled:true}") boolean swaggerEnabled)
            throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilter(accessTokenFilter(jwtDecoder))
                .addFilterBefore(
                        new PublicApiBodyLimitFilter(PUBLIC_API, resolver),
                        BearerTokenAuthenticationFilter.class)
                .authorizeHttpRequests(
                        auth -> {
                            auth.requestMatchers(PUBLIC_PATHS).permitAll();
                            auth.requestMatchers(PUBLIC_API).permitAll();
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

    // oauth2ResourceServer() DSL은 /.well-known/oauth-protected-resource까지 공개하므로 필터만 직접 등록한다
    private BearerTokenAuthenticationFilter accessTokenFilter(JwtDecoder jwtDecoder) {
        JwtAuthenticationProvider provider = new JwtAuthenticationProvider(jwtDecoder);
        provider.setJwtAuthenticationConverter(SecurityConfig::toAuthentication);

        BearerTokenAuthenticationConverter bearerToken = new BearerTokenAuthenticationConverter();
        BearerTokenAuthenticationFilter filter =
                new BearerTokenAuthenticationFilter(
                        new ProviderManager(provider),
                        // 앱이 모든 요청에 토큰을 붙여도, 만료된 토큰 때문에 재발급 같은 공개 API가 막히지 않게 한다
                        request ->
                                PUBLIC_API.matches(request) ? null : bearerToken.convert(request));
        filter.setAuthenticationEntryPoint(authenticationEntryPoint);
        return filter;
    }

    // 컨트롤러가 @AuthenticationPrincipal Long userId로 받도록 주체를 회원 번호로 둔다
    private static AbstractAuthenticationToken toAuthentication(Jwt jwt) {
        return UsernamePasswordAuthenticationToken.authenticated(
                Long.valueOf(jwt.getSubject()), null, List.of());
    }

    private static RequestMatcher publicApi(HttpMethod method, String path) {
        return PathPatternRequestMatcher.pathPattern(method, path);
    }
}
