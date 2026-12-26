package com.salect.global.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.TestcontainersConfiguration;
import com.salect.auth.service.AccessTokenIssuer;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 본문 크기 제한을 실제 Tomcat으로 확인한다. 길이를 알리지 않는 요청(chunked)은 MockMvc로 만들 수 없다. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "ADMIN_TOKEN=" + PublicApiBodyLimitFlowTest.ADMIN_TOKEN)
@Import(TestcontainersConfiguration.class)
class PublicApiBodyLimitFlowTest {

    static final String ADMIN_TOKEN = "test-only-admin-token-0123456789-0123456789";

    private static final String SAMPLE = "/api/v1/combinations/sample";
    private static final String JSON = "application/json";
    private static final int LIMIT = 512 * 1024;
    // 서버가 남은 본문을 버리고 연결을 정상으로 끝낼 수 있는 크기다
    private static final int TOO_LARGE = LIMIT + 100_000;

    private final HttpClient client =
            HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @LocalServerPort private int port;
    @Autowired private AccessTokenIssuer accessTokenIssuer;
    @Autowired private JdbcTemplate jdbc;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("공개 API는 본문을 512KB까지 받고, 1바이트라도 넘으면 400(C001)이다")
    void publicApi_bodySize_isLimited(boolean isChunked) throws Exception {
        assertThat(
                        send("POST", SAMPLE, JSON, padded("{\"items\":[]}", LIMIT), isChunked)
                                .statusCode())
                .isEqualTo(200);

        assertRejected(send("POST", SAMPLE, JSON, padded("{\"items\":[]}", LIMIT + 1), isChunked));
    }

    @ParameterizedTest
    @CsvSource({
        "/api/v1/auth/social/login",
        "/api/v1/auth/demo/login",
        "/api/v1/auth/signup",
        "/api/v1/auth/refresh"
    })
    @DisplayName("다른 공개 API에도 같은 제한이 걸린다")
    void otherPublicApis_tooLarge_areRejected(String path) throws Exception {
        assertRejected(send("POST", path, JSON, padded("{}", TOO_LARGE), false));
        assertRejected(send("POST", path, JSON, padded("{}", TOO_LARGE), true));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"application/x-www-form-urlencoded", "multipart/form-data; boundary=part"})
    @DisplayName("폼으로 보낸 큰 본문은 서버가 폼으로 읽지 않고 415로 끝난다")
    void publicApi_largeForm_isNotParsed(String contentType) throws Exception {
        String part = "--part\r\nContent-Disposition: form-data; name=\"a\"\r\n\r\n";
        // 닫는 표시가 없어 폼으로 읽으면 형식 오류가 난다
        HttpResponse<String> response =
                send("POST", SAMPLE, contentType, padded(part, TOO_LARGE), true);

        assertThat(response.statusCode()).isEqualTo(415);
    }

    @Test
    @DisplayName("로그인이 필요한 API와 운영진 가격 등록은 512KB가 넘어도 그대로 받는다")
    void protectedApis_largeBody_areAccepted() throws Exception {
        Long userId =
                jdbc.queryForObject(
                        "insert into users (created_at, updated_at) values (now(), now())"
                                + " returning id",
                        Long.class);
        String token = accessTokenIssuer.issue(userId).value();
        for (boolean isChunked : new boolean[] {false, true}) {
            assertThat(
                            send(
                                            "POST",
                                            "/api/v1/combinations/preview",
                                            JSON,
                                            padded("{\"wishlistItemIds\":[]}", TOO_LARGE),
                                            isChunked,
                                            "Authorization",
                                            "Bearer " + token)
                                    .statusCode())
                    .isEqualTo(200);
            assertThat(
                            send(
                                            "PUT",
                                            "/internal/admin/price-records",
                                            JSON,
                                            padded(
                                                    "{\"items\":[{\"name\":\"가짜 니트\","
                                                            + "\"salePrice\":1,"
                                                            + "\"observedOn\":\"2026-12-01\"}]}",
                                                    TOO_LARGE),
                                            isChunked,
                                            "X-Admin-Token",
                                            ADMIN_TOKEN)
                                    .statusCode())
                    .isEqualTo(200);
        }
    }

    private static void assertRejected(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValue("application/problem+json");
        assertThat(response.body())
                .contains("\"code\":\"C001\"", "\"detail\":\"입력값이 올바르지 않습니다.\"")
                // 본문을 다 읽고 값을 검사해서 나온 400이 아니다
                .doesNotContain("fieldErrors")
                .contains("\"instance\":\"" + response.uri().getPath() + "\"");
    }

    private static byte[] padded(String text, int size) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        byte[] padded = new byte[size];
        Arrays.fill(padded, (byte) ' ');
        System.arraycopy(bytes, 0, padded, 0, bytes.length);
        return padded;
    }

    private HttpResponse<String> send(
            String method,
            String path,
            String contentType,
            byte[] body,
            boolean isChunked,
            String... headers)
            throws Exception {
        HttpRequest.Builder request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Content-Type", contentType)
                        .method(
                                method,
                                isChunked
                                        ? BodyPublishers.ofInputStream(
                                                () -> new ByteArrayInputStream(body))
                                        : BodyPublishers.ofByteArray(body));
        if (headers.length > 0) {
            request.headers(headers);
        }
        return client.send(
                request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
