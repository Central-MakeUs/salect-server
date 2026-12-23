package com.salect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.salect.auth.dto.TokenResponse;
import com.salect.global.security.JwtConfig;
import com.salect.support.Concurrently;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 만료된 Refresh Token만 지워지고, 재발급과 겹쳐도 서로 방해하지 않는지 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import({
    RefreshTokenCleanupService.class,
    BatchDeleter.class,
    TokenService.class,
    AccessTokenIssuer.class,
    JwtConfig.class
})
class RefreshTokenCleanupServiceTest {

    @Autowired private RefreshTokenCleanupService cleanupService;
    @Autowired private TokenService tokenService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MutableClock clock;
    @Autowired private TransactionTemplate transactionTemplate;

    private Long userId;

    @BeforeEach
    void setUp() {
        userId =
                jdbc.queryForObject(
                        "insert into users (created_at, updated_at) values (now(), now())"
                                + " returning id",
                        Long.class);
    }

    @Test
    @DisplayName("만료된 지 1시간이 된 토큰은 지우고, 만료 전 토큰은 남겨 재발급된다")
    void deleteExpired_mixedTokens_keepsValidOnly() {
        tokenService.issue(userId);
        clock.advance(Duration.ofHours(2));
        TokenResponse valid = tokenService.issue(userId);
        clock.advance(Duration.ofDays(60).minusHours(1));

        cleanupService.deleteExpired();

        assertThat(tokenIds()).containsExactly(2L);
        assertThat(tokenService.refresh(valid.refreshToken()).refreshToken()).isNotNull();
    }

    @Test
    @DisplayName("만료된 지 1시간이 안 된 토큰은 남긴다")
    void deleteExpired_justExpired_isKept() {
        tokenService.issue(userId);
        clock.advance(Duration.ofDays(60).plusHours(1).minusSeconds(1));

        cleanupService.deleteExpired();

        assertThat(tokenIds()).containsExactly(1L);
    }

    @Test
    @DisplayName("쓴 토큰이라도 만료 전이면 남긴다 (탈취 감지에 쓴다)")
    void deleteExpired_usedButNotExpired_isKept() {
        String first = tokenService.issue(userId).refreshToken();
        tokenService.refresh(first);
        clock.advance(Duration.ofDays(59));

        cleanupService.deleteExpired();

        assertThat(tokenIds()).containsExactly(1L, 2L);
    }

    @Test
    @DisplayName("유효한 토큰이 있는 family는 만료된 첫 행만 남기고, 유효한 토큰은 재발급된다")
    void deleteExpired_familyWithValidToken_keepsFirstRow() {
        String latest = familyWithExpiredFirstAndSecond();

        cleanupService.deleteExpired();

        assertThat(tokenIds()).containsExactly(1L, 3L);
        assertThat(tokenService.refresh(latest).refreshToken()).isNotNull();
    }

    @Test
    @DisplayName("모두 만료된 family는 첫 행까지 지운다")
    void deleteExpired_familyFullyExpired_isRemoved() {
        familyWithExpiredFirstAndSecond();
        clock.advance(Duration.ofDays(60));

        cleanupService.deleteExpired();

        assertThat(tokenIds()).isEmpty();
    }

    @Test
    @DisplayName("한 번에 지우는 양보다 많이 쌓여 있어도 모두 지운다")
    void deleteExpired_moreThanOneBatch_deletesAll() {
        insertExpired(1_201);

        cleanupService.deleteExpired();

        assertThat(tokenIds()).isEmpty();
    }

    @Test
    @DisplayName("다른 요청이 잠근 행은 기다리지 않고 건너뛰며, 나머지는 지운다")
    void deleteExpired_lockedRow_isSkippedWithoutWaiting() {
        insertExpired(3);

        transactionTemplate.executeWithoutResult(
                status -> {
                    jdbc.queryForList("select id from refresh_tokens where id = 2 for update");
                    assertFinishes(cleanupInOtherThread());
                });

        assertThat(tokenIds()).containsExactly(2L);
    }

    @Test
    @DisplayName("재발급이 커밋되기 전에 정리가 돌아도 서로 기다리지 않고, 새 토큰을 쓸 수 있다")
    void deleteExpired_duringRefresh_doesNotDisturb() {
        String latest = familyWithExpiredFirstAndSecond();

        TokenResponse refreshed =
                transactionTemplate.execute(
                        status -> {
                            TokenResponse tokens = tokenService.refresh(latest);
                            assertFinishes(cleanupInOtherThread());
                            return tokens;
                        });

        assertThatCode(() -> tokenService.refresh(refreshed.refreshToken()))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("만료 직전에 시작한 재발급은 그사이 만료되고 정리가 돌아도 성공한다")
    void deleteExpired_tokenExpiresDuringRefresh_refreshSucceeds() {
        String latest = familyWithExpiredFirstAndSecond();
        clock.advance(Duration.ofDays(29).minusSeconds(1));

        TokenResponse refreshed =
                transactionTemplate.execute(
                        status -> {
                            TokenResponse tokens = tokenService.refresh(latest);
                            clock.advance(Duration.ofSeconds(1));
                            assertFinishes(cleanupInOtherThread());
                            return tokens;
                        });

        assertThat(tokenService.refresh(refreshed.refreshToken()).refreshToken()).isNotNull();
    }

    @RepeatedTest(10)
    @DisplayName("정리 두 건과 재발급이 한꺼번에 와도 재발급은 성공하고 오류가 없다")
    void deleteExpired_concurrentWithRefresh_allSucceed() throws Exception {
        String latest = familyWithExpiredFirstAndSecond();
        insertExpired(1_201);

        List<Object> results =
                Concurrently.run(this::cleanup, () -> tokenService.refresh(latest), this::cleanup);

        assertThat(results.get(0)).isEqualTo("done");
        assertThat(results.get(1)).isInstanceOf(TokenResponse.class);
        assertThat(results.get(2)).isEqualTo("done");
    }

    /** 토큰 1, 2는 만료됐고 3만 유효한 family를 만들어 3을 돌려준다. */
    private String familyWithExpiredFirstAndSecond() {
        String first = tokenService.issue(userId).refreshToken();
        clock.advance(Duration.ofDays(1));
        String second = tokenService.refresh(first).refreshToken();
        clock.advance(Duration.ofDays(30));
        String third = tokenService.refresh(second).refreshToken();
        clock.advance(Duration.ofDays(31));
        return third;
    }

    private void insertExpired(int count) {
        jdbc.update(
                "insert into refresh_tokens (user_id, family_id, token_hash, expires_at, created_at)"
                        + " select ?, gen_random_uuid(), 'expired-' || n, timestamptz '2020-03-01',"
                        + " timestamptz '2020-01-01' from generate_series(1, ?) n",
                userId,
                count);
    }

    private Object cleanup() {
        cleanupService.deleteExpired();
        return "done";
    }

    private CompletableFuture<Object> cleanupInOtherThread() {
        return CompletableFuture.supplyAsync(this::cleanup);
    }

    private static void assertFinishes(CompletableFuture<Object> cleanup) {
        assertThat(cleanup).succeedsWithin(5, TimeUnit.SECONDS);
    }

    private List<Long> tokenIds() {
        return jdbc.queryForList("select id from refresh_tokens order by id", Long.class);
    }
}
