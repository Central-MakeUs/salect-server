package com.salect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.auth.dto.TokenResponse;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.JwtConfig;
import com.salect.support.Concurrently;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.transaction.support.TransactionTemplate;

@ServiceDbTest
@Import({TokenService.class, AccessTokenIssuer.class, JwtConfig.class})
class TokenServiceTest {

    @Autowired private TokenService tokenService;
    @Autowired private JwtDecoder jwtDecoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MutableClock clock;
    @Autowired private TransactionTemplate transactionTemplate;

    private Long userId;

    @BeforeEach
    void setUp() {
        userId = insertUser();
    }

    @Test
    @DisplayName("로그인하면 Access Token과 60일짜리 Refresh Token을 준다")
    void issue_user_returnsTokenPair() {
        TokenResponse tokens = tokenService.issue(userId);

        assertThat(jwtDecoder.decode(tokens.accessToken()).getSubject())
                .isEqualTo(userId.toString());
        assertThat(tokens.accessTokenExpiresAt())
                .isEqualTo(clock.instant().plus(Duration.ofMinutes(30)));
        assertThat(tokens.refreshTokenExpiresAt())
                .isEqualTo(clock.instant().plus(Duration.ofDays(60)));
        // 256비트를 base64url로 쓰면 43자다
        assertThat(tokens.refreshToken()).matches("[A-Za-z0-9_-]{43}");
    }

    @Test
    @DisplayName("Refresh Token은 원문이 아니라 SHA-256 해시로 저장한다")
    void issue_user_storesOnlyHash() {
        String refreshToken = tokenService.issue(userId).refreshToken();

        assertThat(
                        jdbc.queryForObject(
                                "select token_hash = encode(sha256(convert_to(?, 'UTF8')), 'hex')"
                                        + " from refresh_tokens",
                                Boolean.class,
                                refreshToken))
                .isTrue();
    }

    @Test
    @DisplayName("재발급하면 같은 family의 새 토큰을 주고 이전 토큰에 사용 시각을 남긴다")
    void refresh_validToken_rotatesWithinFamily() {
        String first = tokenService.issue(userId).refreshToken();

        TokenResponse second = tokenService.refresh(first);

        assertThat(second.refreshToken()).isNotNull().isNotEqualTo(first);
        assertThat(jwtDecoder.decode(second.accessToken()).getSubject())
                .isEqualTo(userId.toString());
        assertThat(countFamilies()).isEqualTo(1);
        assertThat(
                        jdbc.queryForList(
                                "select used_at is not null from refresh_tokens order by id",
                                Boolean.class))
                .containsExactly(true, false);
    }

    @Test
    @DisplayName("이미 쓴 토큰이 60초 안에 다시 오면 응답 유실로 보고 새로 발급한다")
    void refresh_reusedWithinSixtySeconds_reissues() {
        String first = tokenService.issue(userId).refreshToken();
        String second = tokenService.refresh(first).refreshToken();
        clock.advance(Duration.ofSeconds(60));

        String third = tokenService.refresh(first).refreshToken();

        assertThat(third).isNotNull().isNotEqualTo(second);
        assertUsable(second);
        assertUsable(third);
    }

    @Test
    @DisplayName("60초는 처음 쓴 시각부터 센다. 다시 써도 늘어나지 않는다")
    void refresh_reusedRepeatedly_doesNotExtendWindow() {
        String first = tokenService.issue(userId).refreshToken();
        tokenService.refresh(first);
        clock.advance(Duration.ofSeconds(40));
        tokenService.refresh(first);
        clock.advance(Duration.ofSeconds(40));

        assertInvalid(first);
    }

    @Test
    @DisplayName("60초가 지나 재사용되면 A004이고, 같은 family의 최신 토큰도 쓸 수 없다")
    void refresh_reusedAfterSixtySeconds_revokesFamily() {
        String first = tokenService.issue(userId).refreshToken();
        String latest = tokenService.refresh(first).refreshToken();
        clock.advance(Duration.ofSeconds(61));

        assertInvalid(first);
        assertInvalid(latest);
    }

    @Test
    @DisplayName("탈취로 폐기해도 다른 기기의 로그인은 유지된다")
    void refresh_reused_keepsOtherFamilies() {
        String first = tokenService.issue(userId).refreshToken();
        String otherDevice = tokenService.issue(userId).refreshToken();
        tokenService.refresh(first);
        clock.advance(Duration.ofSeconds(61));

        assertInvalid(first);

        assertUsable(otherDevice);
    }

    @Test
    @DisplayName("60일이 지난 토큰은 A004다")
    void refresh_expiredToken_fails() {
        String token = tokenService.issue(userId).refreshToken();
        clock.advance(Duration.ofDays(60));

        assertInvalid(token);
    }

    @Test
    @DisplayName("발급한 적 없는 토큰은 A004다")
    void refresh_unknownToken_fails() {
        assertInvalid("unknown-token");
    }

    @Test
    @DisplayName("로그아웃하면 그 기기의 토큰만 모두 쓸 수 없게 된다")
    void logout_ownToken_revokesOnlyThatFamily() {
        String first = tokenService.issue(userId).refreshToken();
        String latest = tokenService.refresh(first).refreshToken();
        String otherDevice = tokenService.issue(userId).refreshToken();

        tokenService.logout(userId, latest);

        assertInvalid(first);
        assertInvalid(latest);
        assertUsable(otherDevice);
    }

    @Test
    @DisplayName("남의 토큰으로 로그아웃해도 그 토큰은 유지된다")
    void logout_otherUsersToken_isIgnored() {
        String othersToken = tokenService.issue(insertUser()).refreshToken();

        tokenService.logout(userId, othersToken);

        assertUsable(othersToken);
    }

    @Test
    @DisplayName("이미 없는 토큰으로 로그아웃해도 오류가 아니다")
    void logout_unknownToken_succeeds() {
        assertThatCode(() -> tokenService.logout(userId, "unknown-token"))
                .doesNotThrowAnyException();
    }

    @RepeatedTest(10)
    @DisplayName("같은 토큰으로 동시에 재발급해도 둘 다 성공하고 같은 family에 남는다")
    void refresh_sameTokenConcurrently_bothSucceed() throws Exception {
        String token = tokenService.issue(userId).refreshToken();

        List<Object> results =
                Concurrently.run(
                        () -> tokenService.refresh(token), () -> tokenService.refresh(token));

        assertThat(results).hasOnlyElementsOfType(TokenResponse.class);
        assertThat(countFamilies()).isEqualTo(1);
        for (Object result : results) {
            assertUsable(((TokenResponse) result).refreshToken());
        }
    }

    @Test
    @DisplayName("최신 토큰 재발급이 커밋되기 전에 탈취가 감지돼도, 막 발급된 토큰까지 폐기된다")
    void refresh_reuseDetectedDuringRotation_leavesNoToken() throws Exception {
        String stolen = tokenService.issue(userId).refreshToken();
        String latest = tokenService.refresh(stolen).refreshToken();
        clock.advance(Duration.ofSeconds(61));

        runWhileRotating(latest, () -> assertInvalid(stolen));

        assertThat(countTokens()).isZero();
    }

    @Test
    @DisplayName("재발급이 커밋되기 전에 로그아웃해도, 막 발급된 토큰까지 폐기된다")
    void logout_duringRotation_leavesNoToken() throws Exception {
        String token = tokenService.issue(userId).refreshToken();

        runWhileRotating(token, () -> tokenService.logout(userId, token));

        assertThat(countTokens()).isZero();
    }

    /** token을 재발급한 트랜잭션을 열어 둔 채 다른 스레드에서 action을 시작하고, 잠시 뒤 커밋한다. */
    private void runWhileRotating(String token, Runnable action) throws Exception {
        CompletableFuture<Void> other =
                transactionTemplate.execute(
                        status -> {
                            tokenService.refresh(token);
                            CompletableFuture<Void> started = CompletableFuture.runAsync(action);
                            assertThatThrownBy(() -> started.get(500, TimeUnit.MILLISECONDS))
                                    .as("재발급이 끝날 때까지 기다려야 한다")
                                    .isInstanceOf(TimeoutException.class);
                            return started;
                        });
        other.get(10, TimeUnit.SECONDS);
    }

    private void assertUsable(String token) {
        assertThatCode(() -> tokenService.refresh(token)).doesNotThrowAnyException();
    }

    private void assertInvalid(String token) {
        assertThatThrownBy(() -> tokenService.refresh(token))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN));
    }

    private Integer countTokens() {
        return jdbc.queryForObject("select count(*) from refresh_tokens", Integer.class);
    }

    private Integer countFamilies() {
        return jdbc.queryForObject(
                "select count(distinct family_id) from refresh_tokens", Integer.class);
    }

    private Long insertUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }
}
