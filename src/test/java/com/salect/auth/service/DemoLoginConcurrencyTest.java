package com.salect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.auth.dto.DemoLoginRequest;
import com.salect.auth.dto.TokenResponse;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.JwtConfig;
import com.salect.global.security.SocialAuthorizationRevoker;
import com.salect.global.security.SocialIdTokenVerifier;
import com.salect.global.security.SocialUnlinker;
import com.salect.support.Concurrently;
import com.salect.support.ServiceDbTest;
import com.salect.user.service.UserDeletionService;
import com.salect.user.service.WithdrawalService;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResponse;
import com.salect.wishlist.service.WishlistService;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/** 데모 로그인이 다른 로그인, 탈퇴, 담기와 겹쳐도 데모 회원이 하나이고 오류와 교착이 없는지 확인한다. */
@ServiceDbTest
@Import({DemoLoginServiceTest.Services.class, JwtConfig.class})
@TestPropertySource(
        properties = {
            "salect.demo-login.enabled=true",
            "salect.demo-login.id=" + DemoLoginServiceTest.LOGIN_ID,
            "salect.demo-login.password=" + DemoLoginServiceTest.PASSWORD,
            "salect.demo-login.items=" + DemoLoginServiceTest.ITEMS
        })
class DemoLoginConcurrencyTest {

    @Autowired private DemoLoginService demoLoginService;
    @Autowired private WithdrawalService withdrawalService;
    @Autowired private UserDeletionService userDeletionService;
    @Autowired private WishlistService wishlistService;
    @Autowired private JwtDecoder jwtDecoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactionTemplate;
    @MockitoBean private SocialIdTokenVerifier idTokenVerifier;
    @MockitoBean private SocialUnlinker unlinker;
    @MockitoBean private SocialAuthorizationRevoker revoker;

    @BeforeEach
    void setUp() {
        jdbc.update("update demo_login_lock set failed_count = 0, locked_until = null");
    }

    @RepeatedTest(10)
    @DisplayName("데모 회원이 없을 때 동시에 로그인해도 회원은 하나이고 모두 그 회원으로 로그인된다")
    void login_concurrentFirstLogins_createOneUser() throws Exception {
        List<Object> results = Concurrently.run(this::login, this::login, this::login, this::login);

        assertThat(results).containsOnly(demoUserId());
        assertThat(count("wishlist_items")).isEqualTo(2);
        assertThat(count("terms_agreements")).isEqualTo(2);
        assertThat(count("refresh_tokens")).isEqualTo(4);
    }

    @RepeatedTest(5)
    @DisplayName("비밀번호를 동시에 틀려도 횟수를 빠뜨리지 않아 10번째에 잠긴다")
    void login_concurrentFailures_areAllCounted() throws Exception {
        Callable<Object> failure = this::loginWithWrongPassword;

        List<Object> results =
                Concurrently.run(
                        failure, failure, failure, failure, failure, failure, failure, failure,
                        failure, failure, failure, failure);

        List<ErrorCode> codes =
                results.stream()
                        .map(result -> ((BusinessException) result).getErrorCode())
                        .toList();
        assertThat(Collections.frequency(codes, ErrorCode.INVALID_DEMO_CREDENTIALS)).isEqualTo(10);
        assertThat(Collections.frequency(codes, ErrorCode.DEMO_LOGIN_LOCKED)).isEqualTo(2);
    }

    @Test
    @DisplayName("탈퇴가 커밋되기 전에 온 로그인은 기다렸다가 새 데모 회원으로 끝난다")
    void login_duringWithdrawal_createsNewUser() throws Exception {
        Long oldUserId = login();

        Object result =
                runBeforeCommitOf(
                        () -> {
                            userDeletionService.delete(oldUserId, List.of());
                            return null;
                        },
                        this::login);

        assertThat(result).isEqualTo(demoUserId()).isNotEqualTo(oldUserId);
        assertThat(count("wishlist_items")).isEqualTo(2);
    }

    @Test
    @DisplayName("로그인이 커밋되기 전에 온 탈퇴는 기다렸다가 막 발급된 토큰까지 지운다")
    void withdraw_duringLogin_leavesNothing() throws Exception {
        Long userId = login();

        assertThat(runBeforeCommitOf(this::login, () -> withdraw(userId))).isEqualTo("done");

        assertThat(count("users")).isZero();
        assertThat(count("refresh_tokens")).isZero();
        assertThat(count("wishlist_items")).isZero();
    }

    @Test
    @DisplayName("담기가 커밋되기 전에 온 로그인은 기다렸다가, 막 담긴 상품을 보고 예시 상품을 담지 않는다")
    void login_duringAdd_doesNotRefill() throws Exception {
        Long userId = login();
        jdbc.update("delete from wishlist_items");

        Object result = runBeforeCommitOf(() -> add(userId), this::login);

        assertThat(result).isEqualTo(userId);
        assertThat(count("wishlist_items")).isEqualTo(1);
    }

    @RepeatedTest(20)
    @DisplayName("로그인, 탈퇴, 담기가 한꺼번에 와도 교착과 예상 밖 오류가 없고 데모 회원은 하나를 넘지 않는다")
    void login_manyConcurrentRequests_neverFails() throws Exception {
        Long userId = login();

        List<Object> results =
                Concurrently.run(
                        this::login,
                        () -> withdraw(userId),
                        () -> add(userId),
                        this::login,
                        () -> withdraw(userId),
                        () -> add(userId));

        assertThat(List.of(results.get(0), results.get(3))).hasOnlyElementsOfType(Long.class);
        assertThat(List.of(results.get(1), results.get(4))).containsOnly("done");
        assertThat(List.of(results.get(2), results.get(5)))
                .allSatisfy(
                        result -> {
                            if (result instanceof BusinessException e) {
                                assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED);
                            } else {
                                assertThat(result).isInstanceOf(WishlistAddResponse.class);
                            }
                        });
        assertThat(count("users")).isLessThanOrEqualTo(1);
        assertThat(count("price_records")).isZero();
    }

    /** first를 처리한 트랜잭션을 열어 둔 채 다른 스레드로 second를 시작하고, 막힌 것을 확인한 뒤 커밋한다. */
    private Object runBeforeCommitOf(Callable<Object> first, Callable<Object> second)
            throws Exception {
        CompletableFuture<Object> waiting =
                transactionTemplate.execute(
                        status -> {
                            call(first);
                            CompletableFuture<Object> started =
                                    CompletableFuture.supplyAsync(() -> call(second));
                            assertThatThrownBy(() -> started.get(500, TimeUnit.MILLISECONDS))
                                    .as("앞선 트랜잭션이 끝날 때까지 기다려야 한다")
                                    .isInstanceOf(TimeoutException.class);
                            return started;
                        });
        return waiting.get(10, TimeUnit.SECONDS);
    }

    private static Object call(Callable<Object> request) {
        try {
            return request.call();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Long login() {
        TokenResponse tokens =
                demoLoginService.login(
                        new DemoLoginRequest(
                                DemoLoginServiceTest.LOGIN_ID, DemoLoginServiceTest.PASSWORD));
        return Long.valueOf(jwtDecoder.decode(tokens.accessToken()).getSubject());
    }

    private Object loginWithWrongPassword() {
        return demoLoginService.login(
                new DemoLoginRequest(DemoLoginServiceTest.LOGIN_ID, "wrong-password"));
    }

    private Object withdraw(Long userId) {
        withdrawalService.withdraw(userId, null);
        return "done";
    }

    private WishlistAddResponse add(Long userId) {
        return wishlistService.add(
                userId,
                new WishlistAddRequest(
                        List.of(
                                new WishlistAddItemRequest(
                                        "브랜드",
                                        "셔츠",
                                        null,
                                        null,
                                        30_000,
                                        null,
                                        Instant.now(),
                                        false,
                                        false))));
    }

    private Long demoUserId() {
        return jdbc.queryForObject("select id from users where is_demo", Long.class);
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
