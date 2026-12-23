package com.salect.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.salect.global.config.ClockConfig;
import com.salect.support.FakeApple;
import com.salect.support.FakeKakao;
import com.salect.support.MutableClock;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.ServerSocket;
import java.net.URI;
import java.time.Duration;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;

/** 로컬 가짜 애플로 요청 규격과, 실패해도 예외와 민감값을 내보내지 않는 것을 확인한다. */
@ExtendWith(OutputCaptureExtension.class)
class AppleRevokerTest {

    private static final String USER_ID = "001234.abcdef0123456789.0123";
    private static final String CODE = FakeApple.AUTHORIZATION_CODE;
    private static final String PRIVATE_KEY = FakeApple.privateKeyPem();
    private static final List<String> TOKEN_ONLY = List.of("/auth/token");
    private static final List<String> TOKEN_THEN_REVOKE = List.of("/auth/token", "/auth/revoke");

    private static final HttpHandler NO_RESPONSE = exchange -> FakeKakao.sleep(8_000);
    private static final HttpHandler STALLED_BODY =
            exchange -> {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, 100);
                exchange.getResponseBody().write('{');
                exchange.getResponseBody().flush();
                FakeKakao.sleep(8_000);
            };

    private final FakeApple apple = new FakeApple();
    private final MutableClock clock = new MutableClock();
    private final AppleRevoker revoker = revokerFor(PRIVATE_KEY);

    @BeforeEach
    void setUp() {
        apple.onToken(apple.issueTokensFor(USER_ID));
    }

    @AfterEach
    void tearDown() {
        apple.close();
    }

    @Test
    @DisplayName("인가 코드를 토큰으로 바꾼 뒤 refresh_token을 폐기하고 성공을 돌려주며, redirect_uri는 보내지 않는다")
    void revoke_validCode_exchangesThenRevokes(CapturedOutput output) {
        assertThat(revoker.revoke(USER_ID, CODE)).isTrue();

        assertThat(apple.requestedPaths()).isEqualTo(TOKEN_THEN_REVOKE);
        assertThat(apple.requests())
                .allSatisfy(
                        request -> {
                            assertThat(request.method()).isEqualTo("POST");
                            assertThat(request.contentType())
                                    .startsWith("application/x-www-form-urlencoded");
                            assertThat(request.form()).containsKey("client_secret");
                        });
        assertThat(withoutClientSecret(0))
                .isEqualTo(
                        Map.of(
                                "client_id",
                                FakeApple.BUNDLE_ID,
                                "code",
                                CODE,
                                "grant_type",
                                "authorization_code"));
        assertThat(withoutClientSecret(1))
                .isEqualTo(
                        Map.of(
                                "client_id",
                                FakeApple.BUNDLE_ID,
                                "token",
                                FakeApple.REFRESH_TOKEN,
                                "token_type_hint",
                                "refresh_token"));
        assertThat(output.getAll()).doesNotContain("실패");
    }

    @Test
    @DisplayName("client_secret은 우리 키로 서명한 5분짜리 ES256 JWT다")
    void revoke_clientSecret_followsDocumentedFormat() throws Exception {
        revoker.revoke(USER_ID, CODE);

        SignedJWT secret = SignedJWT.parse(apple.requests().getFirst().form().get("client_secret"));
        assertThat(secret.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.ES256);
        assertThat(secret.getHeader().getKeyID()).isEqualTo(FakeApple.KEY_ID);
        assertThat(secret.verify(new ECDSAVerifier(FakeApple.clientPublicKey()))).isTrue();
        assertThat(secret.getJWTClaimsSet())
                .isEqualTo(
                        new JWTClaimsSet.Builder()
                                .issuer(FakeApple.TEAM_ID)
                                .subject(FakeApple.BUNDLE_ID)
                                .audience("https://appleid.apple.com")
                                .issueTime(Date.from(clock.instant()))
                                .expirationTime(
                                        Date.from(clock.instant().plus(Duration.ofMinutes(5))))
                                .build());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    @DisplayName("인가 코드가 없으면 요청하지 않고 경고를 남기며 실패를 돌려준다")
    void revoke_withoutCode_doesNotRequest(String code, CapturedOutput output) {
        assertThat(revoker.revoke(USER_ID, code)).isFalse();

        assertThat(apple.requests()).isEmpty();
        assertThat(output.getAll()).contains("애플 연결 끊기 실패: 인가 코드 없음");
    }

    @ParameterizedTest
    @CsvSource({
        "'',KEY,BUNDLE,true",
        "TEAM,'',BUNDLE,true",
        "TEAM,KEY,'',true",
        "TEAM,KEY,BUNDLE,"
    })
    @DisplayName("설정이 하나라도 비어 있으면 요청하지 않고 경고를 남기며 실패를 돌려준다")
    void revoke_notConfigured_doesNotRequest(
            String teamId, String keyId, String bundleId, Boolean hasKey, CapturedOutput output) {
        AppleRevoker unconfigured =
                revokerFor(bundleId, teamId, keyId, hasKey == null ? " " : PRIVATE_KEY);

        assertThat(unconfigured.revoke(USER_ID, CODE)).isFalse();

        assertThat(apple.requests()).isEmpty();
        assertThat(output.getAll()).contains("애플 연결 끊기 실패: 설정 없음");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "400 | {\"error\":\"invalid_grant\"}",
                "401 | {\"error\":\"invalid_client\"}",
                "500 | {}",
                "503 | ''",
                "302 | {}",
                "200 | not-json",
                "200 | ''",
                "200 | {}",
                "200 | {\"refresh_token\":\"r\"}",
                "200 | {\"refresh_token\":\"r\",\"id_token\":\"not-a-jwt\"}"
            })
    @DisplayName("코드 교환이 실패하거나 응답을 읽을 수 없으면 폐기를 부르지 않고 실패를 돌려준다")
    void revoke_exchangeFails_stops(int status, String body, CapturedOutput output) {
        apple.onToken(FakeApple.respond(status, body));

        assertThat(revoker.revoke(USER_ID, CODE)).isFalse();

        assertThat(apple.requestedPaths()).isEqualTo(TOKEN_ONLY);
        assertThat(output.getAll()).contains("애플 연결 끊기 실패");
    }

    @Test
    @DisplayName("정해진 오류 코드는 로그에 남겨 원인을 구분하고, 모르는 값은 그대로 찍지 않는다")
    void revoke_exchangeFails_logsKnownErrorOnly(CapturedOutput output) {
        apple.onToken(FakeApple.respond(400, "{\"error\":\"invalid_grant\"}"));
        revoker.revoke(USER_ID, CODE);
        apple.onToken(FakeApple.respond(400, "{\"error\":\"" + CODE + "\"}"));
        revoker.revoke(USER_ID, CODE);

        assertThat(output.getAll())
                .contains("status=400, error=invalid_grant")
                .contains("status=400, error=unknown")
                .doesNotContain(CODE);
    }

    @Test
    @DisplayName("refresh_token이 없으면 폐기를 부르지 않고 실패를 돌려준다")
    void revoke_withoutRefreshToken_stops() {
        apple.onToken(
                FakeApple.respond(
                        200, "{\"id_token\":\"" + apple.idToken(USER_ID, "nonce") + "\"}"));

        assertThat(revoker.revoke(USER_ID, CODE)).isFalse();

        assertThat(apple.requestedPaths()).isEqualTo(TOKEN_ONLY);
    }

    @Test
    @DisplayName("다른 애플 계정으로 인증한 코드면 그 계정의 연결을 끊지 않고 실패를 돌려준다")
    void revoke_otherAccount_stops(CapturedOutput output) {
        apple.onToken(apple.issueTokensFor("009999.other.9999"));

        assertThat(revoker.revoke(USER_ID, CODE)).isFalse();

        assertThat(apple.requestedPaths()).isEqualTo(TOKEN_ONLY);
        assertThat(output.getAll()).contains("애플 연결 끊기 실패: 다른 애플 계정");
    }

    @ParameterizedTest
    @ValueSource(ints = {302, 400, 500})
    @DisplayName("폐기가 실패하면 예외 없이 실패를 돌려주고 다시 시도하지 않는다")
    void revoke_revokeFails_endsQuietly(int status, CapturedOutput output) {
        apple.onRevoke(FakeApple.respond(status, "{\"error\":\"invalid_request\"}"));

        assertThat(revoker.revoke(USER_ID, CODE)).isFalse();

        assertThat(apple.requestedPaths()).isEqualTo(TOKEN_THEN_REVOKE);
        assertThat(output.getAll()).contains("애플 연결 끊기 실패", "status=" + status);
    }

    static Stream<Named<HttpHandler>> hangs() {
        return Stream.of(Named.of("응답 없음", NO_RESPONSE), Named.of("본문이 중간에 멈춤", STALLED_BODY));
    }

    @ParameterizedTest
    @MethodSource("hangs")
    @Timeout(5)
    @DisplayName("코드 교환이 3초 안에 끝나지 않으면 포기하고 실패를 돌려준다")
    void revoke_exchangeHangs_timesOut(HttpHandler hang) {
        apple.onToken(hang);

        assertThat(revoker.revoke(USER_ID, CODE)).isFalse();

        assertThat(apple.requestedPaths()).isEqualTo(TOKEN_ONLY);
    }

    @Test
    @Timeout(5)
    @DisplayName("폐기 응답이 3초 안에 오지 않으면 포기하고 실패를 돌려준다")
    void revoke_revokeHangs_timesOut() {
        apple.onRevoke(NO_RESPONSE);

        assertThat(revoker.revoke(USER_ID, CODE)).isFalse();

        assertThat(apple.requestedPaths()).isEqualTo(TOKEN_THEN_REVOKE);
    }

    @Test
    @Timeout(5)
    @DisplayName("폐기가 200을 줬으면 본문이 중간에 멈춰도 3초 안에 끝내고 성공을 돌려준다")
    void revoke_revokeBodyStalls_succeeds() {
        apple.onRevoke(STALLED_BODY);

        assertThat(revoker.revoke(USER_ID, CODE)).isTrue();

        assertThat(apple.requestedPaths()).isEqualTo(TOKEN_THEN_REVOKE);
    }

    @Test
    @DisplayName("연결할 수 없으면 예외 없이 실패를 돌려준다")
    void revoke_connectionRefused_endsQuietly(CapturedOutput output) throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        URI closed = URI.create("http://localhost:" + closedPort);
        AppleRevoker unreachable =
                new AppleRevoker(
                        appleProperties(FakeApple.BUNDLE_ID),
                        new AppleRevokeProperties(
                                FakeApple.TEAM_ID, FakeApple.KEY_ID, PRIVATE_KEY, closed, closed),
                        clock);

        assertThat(unreachable.revoke(USER_ID, CODE)).isFalse();

        assertThat(output.getAll()).contains("애플 연결 끊기 실패");
    }

    @Test
    @DisplayName("디버그 로그를 켜도 코드, 토큰, client_secret, 개인 키, 사용자 식별자가 로그에 남지 않는다")
    void revoke_debugLogging_doesNotLeak(CapturedOutput output) {
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        Level original = root.getLevel();
        root.setLevel(Level.TRACE);
        try {
            AppleRevoker target = revokerFor(PRIVATE_KEY);
            target.revoke(USER_ID, CODE);
            apple.onRevoke(FakeApple.respond(400, "{\"error\":\"" + USER_ID + "\"}"));
            target.revoke(USER_ID, CODE);
            apple.onToken(FakeApple.respond(200, "{\"refresh_token\":[\"" + CODE + "\"]"));
            target.revoke(USER_ID, CODE);
            apple.onToken(apple.issueTokensFor("009999.other.9999"));
            target.revoke(USER_ID, CODE);
        } finally {
            root.setLevel(original);
        }

        assertThat(output.getAll())
                .contains("애플 연결 끊기 실패")
                .doesNotContain(CODE)
                .doesNotContain(FakeApple.REFRESH_TOKEN)
                .doesNotContain(FakeApple.ACCESS_TOKEN)
                .doesNotContain(USER_ID)
                .doesNotContain("009999.other.9999")
                .doesNotContain("eyJ")
                .doesNotContain(PRIVATE_KEY.lines().skip(1).findFirst().orElseThrow());
    }

    @Test
    @DisplayName("개인 키의 줄바꿈이 CRLF이거나 끝에 줄바꿈이 더 있어도 읽는다")
    void privateKey_otherLineBreaks_isAccepted() {
        revokerFor(PRIVATE_KEY.replace("\n", "\r\n") + "\r\n").revoke(USER_ID, CODE);

        assertThat(apple.requestedPaths()).isEqualTo(TOKEN_THEN_REVOKE);
    }

    static Stream<Named<String>> malformedKeys() {
        String body = PRIVATE_KEY.lines().skip(1).findFirst().orElseThrow();
        return Stream.of(
                Named.of("PEM이 아님", "not-a-pem-" + body),
                Named.of("머리글 없음", body),
                Named.of("잘린 키", PRIVATE_KEY.replace(body, body.substring(0, 20))),
                Named.of("Base64가 아님", PRIVATE_KEY.replace(body, "!!" + body)),
                Named.of("다른 곡선(P-384)", FakeApple.pem(FakeApple.newEcKey("secp384r1"))));
    }

    @ParameterizedTest
    @MethodSource("malformedKeys")
    @DisplayName("개인 키 형식이 틀리면 만들 수 없고, 오류에 키 내용을 노출하지 않는다")
    void privateKey_malformed_failsWithoutLeaking(String malformed) {
        Throwable failure = catchThrowable(() -> revokerFor(malformed));

        assertThat(failure).isInstanceOf(IllegalStateException.class);
        StringWriter trace = new StringWriter();
        failure.printStackTrace(new PrintWriter(trace));
        assertThat(trace.toString()).contains("APPLE_PRIVATE_KEY");
        assertNoKeyContent(trace.toString(), malformed);
    }

    @Test
    @DisplayName("팀 ID와 키 ID가 없어도 개인 키 형식이 틀리면 만들 수 없다")
    void privateKey_malformedWithoutIds_fails() {
        assertThatThrownBy(() -> revokerFor(FakeApple.BUNDLE_ID, "", "", "not-a-pem"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("줄바꿈이 있는 APPLE_PRIVATE_KEY를 application.yml로 받아 시작한다")
    void application_multilinePrivateKey_starts() {
        try (ConfigurableApplicationContext context = startWith(PRIVATE_KEY)) {
            assertThat(context.getBean(AppleRevokeProperties.class).privateKey())
                    .isEqualTo(PRIVATE_KEY);
        }
    }

    @Test
    @DisplayName("APPLE_PRIVATE_KEY 형식이 틀리면 서버가 뜨지 않고, 시작 실패 로그에 키 내용이 없다")
    void application_malformedPrivateKey_failsWithoutLeaking(CapturedOutput output) {
        String malformed = "not-a-pem-" + PRIVATE_KEY.lines().skip(1).findFirst().orElseThrow();

        assertThatThrownBy(() -> startWith(malformed)).hasStackTraceContaining("APPLE_PRIVATE_KEY");

        assertThat(output.getAll()).contains("APPLE_PRIVATE_KEY");
        assertNoKeyContent(output.getAll(), malformed);
    }

    @Test
    @DisplayName("설정 객체를 문자열로 바꿔도 개인 키가 보이지 않는다")
    void properties_toString_masksPrivateKey() {
        assertThat(
                        new AppleRevokeProperties(
                                        FakeApple.TEAM_ID,
                                        FakeApple.KEY_ID,
                                        PRIVATE_KEY,
                                        apple.uri("/auth/token"),
                                        apple.uri("/auth/revoke"))
                                .toString())
                .contains("/auth/revoke")
                .doesNotContain("PRIVATE KEY");
    }

    private static ConfigurableApplicationContext startWith(String privateKey) {
        return new SpringApplicationBuilder(ClockConfig.class, AppleRevoker.class)
                .web(WebApplicationType.NONE)
                .run("--APPLE_PRIVATE_KEY=" + privateKey);
    }

    private static void assertNoKeyContent(String text, String key) {
        assertThat(key.lines().filter(line -> !line.startsWith("-----")))
                .allSatisfy(line -> assertThat(text).doesNotContain(line));
    }

    private Map<String, String> withoutClientSecret(int index) {
        Map<String, String> form = new HashMap<>(apple.requests().get(index).form());
        form.remove("client_secret");
        return form;
    }

    private AppleRevoker revokerFor(String privateKey) {
        return revokerFor(FakeApple.BUNDLE_ID, FakeApple.TEAM_ID, FakeApple.KEY_ID, privateKey);
    }

    private AppleRevoker revokerFor(
            String bundleId, String teamId, String keyId, String privateKey) {
        return new AppleRevoker(
                appleProperties(bundleId),
                new AppleRevokeProperties(
                        teamId,
                        keyId,
                        privateKey,
                        apple.uri("/auth/token"),
                        apple.uri("/auth/revoke")),
                clock);
    }

    private AppleProperties appleProperties(String bundleId) {
        return new AppleProperties(bundleId, FakeApple.ISSUER, apple.jwkSetUri());
    }
}
