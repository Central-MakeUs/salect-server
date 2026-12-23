package com.salect.global.security;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ExchangeFunction;

/** 인가 코드를 토큰으로 바꾼 뒤 refresh_token을 폐기해 애플 연결을 끊는다. 설정이 비어 있으면 요청하지 않는다. */
@Slf4j
@Component
@EnableConfigurationProperties({AppleProperties.class, AppleRevokeProperties.class})
public class AppleRevoker implements SocialAuthorizationRevoker {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(3);
    private static final Set<String> KNOWN_ERRORS =
            Set.of(
                    "invalid_request",
                    "invalid_client",
                    "invalid_grant",
                    "unauthorized_client",
                    "unsupported_grant_type",
                    "invalid_scope");

    private final AppleProperties properties;
    private final AppleRevokeProperties revokeProperties;
    private final boolean configured;
    private final AppleClientSecretIssuer clientSecretIssuer;
    private final RestClient restClient;

    public AppleRevoker(
            AppleProperties properties, AppleRevokeProperties revokeProperties, Clock clock) {
        this.properties = properties;
        this.revokeProperties = revokeProperties;
        // 다른 값이 비어 있어도 개인 키 형식이 틀리면 여기서 서버 시작을 막는다
        this.clientSecretIssuer =
                StringUtils.hasText(revokeProperties.privateKey())
                        ? new AppleClientSecretIssuer(properties, revokeProperties, clock)
                        : null;
        this.configured =
                clientSecretIssuer != null
                        && Stream.of(
                                        properties.bundleId(),
                                        revokeProperties.teamId(),
                                        revokeProperties.keyId())
                                .allMatch(StringUtils::hasText);
        this.restClient = RestClient.builder().requestFactory(requestFactory()).build();
        if (!configured) {
            log.warn("애플 키 설정이 없어 탈퇴할 때 애플 연결을 끊지 못합니다.");
        }
    }

    @Override
    public boolean revoke(String providerUserId, String authorizationCode) {
        if (!configured) {
            log.warn("애플 연결 끊기 실패: 설정 없음");
            return false;
        }
        if (!StringUtils.hasText(authorizationCode)) {
            log.warn("애플 연결 끊기 실패: 인가 코드 없음");
            return false;
        }
        try {
            return exchangeAndRevoke(providerUserId, authorizationCode);
        } catch (JOSEException | ParseException | RuntimeException e) {
            // 예외 메시지에 토큰이나 응답 본문이 들어 있을 수 있어 클래스 이름만 남긴다
            log.warn("애플 연결 끊기 실패: {}", e.getClass().getSimpleName());
            return false;
        }
    }

    private boolean exchangeAndRevoke(String providerUserId, String authorizationCode)
            throws JOSEException, ParseException {
        String clientSecret = clientSecretIssuer.issue();
        TokenResponse tokens = exchange(clientSecret, authorizationCode);
        if (tokens == null) {
            return false;
        }
        // 애플에서 TLS로 직접 받은 토큰이라 서명은 다시 확인하지 않는다
        String subject = SignedJWT.parse(tokens.idToken()).getJWTClaimsSet().getSubject();
        if (!providerUserId.equals(subject)) {
            log.warn("애플 연결 끊기 실패: 다른 애플 계정");
            return false;
        }
        return requestRevoke(clientSecret, tokens.refreshToken());
    }

    /** 실패하면 경고를 남기고 null을 돌려준다. */
    private TokenResponse exchange(String clientSecret, String authorizationCode) {
        return post(
                revokeProperties.tokenUri(),
                Map.of(
                        "client_id",
                        properties.bundleId(),
                        "client_secret",
                        clientSecret,
                        "grant_type",
                        "authorization_code",
                        "code",
                        authorizationCode),
                (request, response) -> readTokens(response));
    }

    private static TokenResponse readTokens(ConvertibleClientHttpResponse response)
            throws IOException {
        if (!isOk("코드 교환", response)) {
            return null;
        }
        TokenResponse tokens = response.bodyTo(TokenResponse.class);
        if (tokens == null
                || !StringUtils.hasText(tokens.refreshToken())
                || !StringUtils.hasText(tokens.idToken())) {
            log.warn("애플 연결 끊기 실패: 응답에 토큰 없음");
            return null;
        }
        return tokens;
    }

    private boolean requestRevoke(String clientSecret, String refreshToken) {
        return post(
                revokeProperties.revokeUri(),
                Map.of(
                        "client_id",
                        properties.bundleId(),
                        "client_secret",
                        clientSecret,
                        "token",
                        refreshToken,
                        "token_type_hint",
                        "refresh_token"),
                (request, response) -> isOk("토큰 폐기", response));
    }

    private <T> T post(URI uri, Map<String, String> form, ExchangeFunction<T> handler) {
        byte[] body =
                form.entrySet().stream()
                        .map(
                                field ->
                                        field.getKey()
                                                + "="
                                                + URLEncoder.encode(
                                                        field.getValue(), StandardCharsets.UTF_8))
                        .collect(Collectors.joining("&"))
                        .getBytes(StandardCharsets.UTF_8);
        return restClient
                .post()
                .uri(uri)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .contentLength(body.length)
                // 객체로 넘기면 RestClient가 디버그 로그에 본문(코드, 토큰)을 찍으므로 직접 쓴다
                .body(output -> output.write(body))
                .exchange(handler);
    }

    private static boolean isOk(String step, ConvertibleClientHttpResponse response)
            throws IOException {
        int status = response.getStatusCode().value();
        if (status == 200) {
            return true;
        }
        log.warn("애플 연결 끊기 실패: {} status={}, error={}", step, status, errorOf(response));
        return false;
    }

    private static String errorOf(ConvertibleClientHttpResponse response) {
        try {
            ErrorResponse body = response.bodyTo(ErrorResponse.class);
            if (body != null && body.error() != null && KNOWN_ERRORS.contains(body.error())) {
                return body.error();
            }
        } catch (RuntimeException e) {
            // 오류 본문을 못 읽어도 상태 코드는 남긴다
        }
        return "unknown";
    }

    // 읽기 시간은 요청을 보낸 때부터 본문을 다 받을 때까지 센다
    private static ClientHttpRequestFactory requestFactory() {
        JdkClientHttpRequestFactory factory =
                new JdkClientHttpRequestFactory(
                        HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
        factory.setReadTimeout(READ_TIMEOUT);
        return factory;
    }

    private record TokenResponse(
            @JsonProperty("refresh_token") String refreshToken,
            @JsonProperty("id_token") String idToken) {

        // record 기본 toString은 토큰을 그대로 보여 준다
        @Override
        public String toString() {
            return "TokenResponse[***]";
        }
    }

    private record ErrorResponse(String error) {}
}
