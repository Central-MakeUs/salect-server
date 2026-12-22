package com.salect.global.security;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.salect.support.FakeKakao;
import com.salect.support.FakeKakao.UnlinkRequest;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** 로컬 가짜 카카오로 요청 규격과 성공·실패 판정을 확인한다. */
@ExtendWith(OutputCaptureExtension.class)
class KakaoUnlinkerTest {

    private static final String ADMIN_KEY = "test-admin-key";
    private static final String USER_ID = "123456789";

    private final FakeKakao kakao = new FakeKakao();
    private final KakaoUnlinker unlinker = unlinkerFor(ADMIN_KEY);

    @AfterEach
    void tearDown() {
        kakao.close();
    }

    @Test
    @DisplayName("어드민 키와 회원번호를 카카오 규격대로 보내고, 성공 응답이면 true다")
    void unlink_success_sendsDocumentedRequest() {
        assertThat(unlinker.unlink(USER_ID)).isTrue();

        assertThat(kakao.unlinkRequests())
                .containsExactly(
                        new UnlinkRequest(
                                "POST",
                                "KakaoAK test-admin-key",
                                "application/x-www-form-urlencoded;charset=utf-8",
                                "target_id_type=user_id&target_id=123456789"));
    }

    @Test
    @DisplayName("이미 연결되지 않은 사용자(400, -101)면 성공으로 본다")
    void unlink_notConnectedUser_returnsTrue() {
        kakao.onUnlink(
                FakeKakao.respondUnlink(400, "{\"code\":-101,\"msg\":\"NotRegisteredUser\"}"));

        assertThat(unlinker.unlink(USER_ID)).isTrue();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "400 | {\"code\":-2,\"msg\":\"invalid\"}",
                "400 | {\"msg\":\"no code\"}",
                "400 | not-json",
                "401 | {\"code\":-401,\"msg\":\"bad key\"}",
                "429 | {\"code\":-10,\"msg\":\"limit\"}",
                "500 | {\"code\":-101,\"msg\":\"wrong status\"}",
                "503 | ''",
                "302 | {\"id\":123456789}",
                "200 | {\"code\":-101}",
                "200 | not-json",
                "200 | ''"
            })
    @DisplayName("그 밖의 오류와 읽을 수 없는 응답은 실패이고 다시 요청하지 않는다")
    void unlink_otherResponse_returnsFalse(int status, String body) {
        kakao.onUnlink(FakeKakao.respondUnlink(status, body));

        assertThat(unlinker.unlink(USER_ID)).isFalse();
        assertThat(kakao.unlinkRequests()).hasSize(1);
    }

    @Test
    @Timeout(5)
    @DisplayName("3초 안에 응답이 없으면 실패다")
    void unlink_noResponse_timesOut() {
        kakao.onUnlink(exchange -> FakeKakao.sleep(8_000));

        assertThat(unlinker.unlink(USER_ID)).isFalse();
    }

    @Test
    @Timeout(5)
    @DisplayName("응답 본문이 중간에 멈춰도 3초를 넘기면 실패다")
    void unlink_stalledBody_timesOut() {
        kakao.onUnlink(
                exchange -> {
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, 100);
                    exchange.getResponseBody().write('{');
                    exchange.getResponseBody().flush();
                    FakeKakao.sleep(8_000);
                });

        assertThat(unlinker.unlink(USER_ID)).isFalse();
    }

    @Test
    @DisplayName("연결할 수 없으면 실패다")
    void unlink_connectionRefused_returnsFalse() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        KakaoUnlinker unreachable =
                new KakaoUnlinker(
                        new KakaoUnlinkProperties(
                                ADMIN_KEY, URI.create("http://localhost:" + closedPort)));

        assertThat(unreachable.unlink(USER_ID)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    @DisplayName("어드민 키가 비어 있으면 요청하지 않고 실패로 처리한다")
    void unlink_withoutAdminKey_doesNotRequest(String adminKey) {
        assertThat(unlinkerFor(adminKey).unlink(USER_ID)).isFalse();
        assertThat(kakao.unlinkRequests()).isEmpty();
    }

    @Test
    @DisplayName("어드민 키 끝에 줄바꿈이 섞여 들어와도 정상 요청한다")
    void unlink_adminKeyWithNewline_isStripped() {
        assertThat(unlinkerFor(ADMIN_KEY + "\n").unlink(USER_ID)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"test-admin-key", "test-admin\nkey"})
    @DisplayName("디버그 로그를 켜도 어드민 키와 회원번호가 로그에 남지 않는다")
    void unlink_debugLogging_doesNotLeak(String adminKey, CapturedOutput output) {
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        Level original = root.getLevel();
        root.setLevel(Level.TRACE);
        try {
            KakaoUnlinker target = unlinkerFor(adminKey);
            target.unlink(USER_ID);
            kakao.onUnlink(FakeKakao.respondUnlink(400, "{\"code\":-2,\"msg\":\"123456789\"}"));
            assertThat(target.unlink(USER_ID)).isFalse();
        } finally {
            root.setLevel(original);
        }

        assertThat(output.getAll())
                .contains("카카오 연결 끊기 실패")
                .doesNotContain("test-admin")
                .doesNotContain(USER_ID);
    }

    @Test
    @DisplayName("설정 객체를 문자열로 바꿔도 어드민 키가 보이지 않는다")
    void properties_toString_masksAdminKey() {
        assertThat(new KakaoUnlinkProperties(ADMIN_KEY, kakao.unlinkUri()).toString())
                .contains("/v1/user/unlink")
                .doesNotContain(ADMIN_KEY);
    }

    private KakaoUnlinker unlinkerFor(String adminKey) {
        return new KakaoUnlinker(new KakaoUnlinkProperties(adminKey, kakao.unlinkUri()));
    }
}
