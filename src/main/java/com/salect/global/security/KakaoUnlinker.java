package com.salect.global.security;

import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;

/** 카카오 어드민 키로 연결 끊기를 요청한다. 키가 없으면 요청하지 않고 실패로 처리한다. */
@Slf4j
@Component
@EnableConfigurationProperties(KakaoUnlinkProperties.class)
public class KakaoUnlinker implements SocialUnlinker {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(3);
    private static final MediaType FORM_UTF8 =
            MediaType.parseMediaType("application/x-www-form-urlencoded;charset=utf-8");
    private static final int NOT_CONNECTED_USER = -101;

    private final KakaoUnlinkProperties properties;
    private final RestClient restClient;

    public KakaoUnlinker(KakaoUnlinkProperties properties) {
        this.properties = properties;
        this.restClient = RestClient.builder().requestFactory(requestFactory()).build();
        if (!StringUtils.hasText(properties.adminKey())) {
            log.warn("카카오 어드민 키가 없어 탈퇴할 때 카카오 연결을 끊지 못합니다.");
        }
    }

    @Override
    public boolean unlink(String providerUserId) {
        if (!StringUtils.hasText(properties.adminKey())) {
            log.warn("카카오 연결 끊기 실패: 어드민 키 없음");
            return false;
        }
        try {
            return request(providerUserId);
        } catch (RuntimeException e) {
            // 예외 메시지에 헤더 값이나 응답 본문이 들어 있을 수 있어 클래스 이름만 남긴다
            log.warn("카카오 연결 끊기 실패: {}", e.getClass().getSimpleName());
            return false;
        }
    }

    private boolean request(String providerUserId) {
        byte[] form =
                ("target_id_type=user_id&target_id="
                                + URLEncoder.encode(providerUserId, StandardCharsets.UTF_8))
                        .getBytes(StandardCharsets.UTF_8);
        return restClient
                .post()
                .uri(properties.uri())
                .header(HttpHeaders.AUTHORIZATION, "KakaoAK " + properties.adminKey())
                .contentType(FORM_UTF8)
                .contentLength(form.length)
                // 객체로 넘기면 RestClient가 디버그 로그에 본문(회원번호)을 찍으므로 직접 쓴다
                .body(output -> output.write(form))
                .exchange((request, response) -> isUnlinked(response));
    }

    private static boolean isUnlinked(ConvertibleClientHttpResponse response) throws IOException {
        int status = response.getStatusCode().value();
        UnlinkResponse body = response.bodyTo(UnlinkResponse.class);
        Integer code = body == null ? null : body.code();
        boolean unlinked =
                (status == 200 && body != null && body.id() != null)
                        || (status == 400 && code != null && code == NOT_CONNECTED_USER);
        if (!unlinked) {
            log.warn("카카오 연결 끊기 실패: status={}, code={}", status, code);
        }
        return unlinked;
    }

    // 읽기 시간은 요청을 보낸 때부터 본문을 다 받을 때까지 센다
    private static ClientHttpRequestFactory requestFactory() {
        JdkClientHttpRequestFactory factory =
                new JdkClientHttpRequestFactory(
                        HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
        factory.setReadTimeout(READ_TIMEOUT);
        return factory;
    }

    private record UnlinkResponse(Long id, Integer code) {}
}
