package com.salect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.salect.auth.dto.DemoLoginRequest;
import com.salect.auth.dto.TokenResponse;
import com.salect.combination.service.SavedCombinationService;
import com.salect.coupon.service.OwnedCouponService;
import com.salect.event.service.CartCouponService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.JwtConfig;
import com.salect.global.security.SocialAuthorizationRevoker;
import com.salect.global.security.SocialIdTokenVerifier;
import com.salect.global.security.SocialUnlinker;
import com.salect.notification.service.UserDeviceService;
import com.salect.product.service.ProductService;
import com.salect.purchase.service.PurchaseService;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.terms.service.TermsService;
import com.salect.user.service.WithdrawalService;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.service.WishlistService;
import java.time.Duration;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** 데모 회원 만들기, 예시 상품, 비밀번호 잠금을 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import({DemoLoginServiceTest.Services.class, JwtConfig.class})
@TestPropertySource(
        properties = {
            "salect.demo-login.enabled=true",
            "salect.demo-login.id=" + DemoLoginServiceTest.LOGIN_ID,
            "salect.demo-login.password=" + DemoLoginServiceTest.PASSWORD,
            "salect.demo-login.items=" + DemoLoginServiceTest.ITEMS
        })
class DemoLoginServiceTest {

    static final String LOGIN_ID = "test-reviewer";
    static final String PASSWORD = "test-only-password-0123456789";
    static final String ITEMS =
            "[{\"brand\": \"브랜드\", \"name\": \"니트\", \"category\": \"TOP\","
                    + " \"subCategory\": \"스웨터\", \"salePrice\": 10000},"
                    + " {\"brand\": \"브랜드\", \"name\": \"코트\", \"category\": \"OUTER\","
                    + " \"salePrice\": 20000}]";

    private static final DemoLoginRequest CORRECT = new DemoLoginRequest(LOGIN_ID, PASSWORD);
    private static final DemoLoginRequest WRONG_PASSWORD =
            new DemoLoginRequest(LOGIN_ID, PASSWORD + "x");
    private static final DemoLoginRequest WRONG_ID = new DemoLoginRequest("someone", PASSWORD);

    @Autowired private DemoLoginService demoLoginService;
    @Autowired private WithdrawalService withdrawalService;
    @Autowired private WishlistService wishlistService;
    @Autowired private JwtDecoder jwtDecoder;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private SocialIdTokenVerifier idTokenVerifier;
    @MockitoBean private SocialUnlinker unlinker;
    @MockitoBean private SocialAuthorizationRevoker revoker;

    @BeforeEach
    void setUp() {
        jdbc.update("update demo_login_lock set failed_count = 0, locked_until = null");
    }

    @Test
    @DisplayName("처음 로그인하면 데모 회원, 필수 약관 동의, 예시 상품이 생기고 가격 기록은 남지 않는다")
    void login_first_createsDemoUser() {
        createOrdinaryUser();

        Long userId = login();

        assertThat(demoUserIds()).containsExactly(userId);
        assertThat(
                        jdbc.queryForList(
                                "select type || version from terms_agreements where user_id = ?"
                                        + " order by type",
                                String.class,
                                userId))
                .containsExactly("AGE_OVER_141", "SERVICE1");
        assertThat(
                        jdbc.queryForObject(
                                "select is_benefit_notification_agreed from users where id = ?",
                                Boolean.class,
                                userId))
                .isFalse();
        assertThat(items(userId))
                .extracting(
                        WishlistItemResponse::name,
                        WishlistItemResponse::category,
                        WishlistItemResponse::subCategory,
                        WishlistItemResponse::salePrice)
                .containsExactlyInAnyOrder(
                        tuple("니트", ProductCategory.TOP, "스웨터", 10_000),
                        tuple("코트", ProductCategory.OUTER, null, 20_000));
        assertThat(items(userId))
                .extracting(WishlistItemResponse::addedAt)
                .containsOnly(clock.instant());
        assertThat(count("price_records")).isZero();
        assertThat(count("refresh_tokens")).isEqualTo(1);
    }

    @Test
    @DisplayName("다시 로그인하면 같은 회원이고, 일부만 지운 위시리스트는 그대로다")
    void login_again_keepsUserAndRemainingItems() {
        Long userId = login();
        WishlistItemResponse remaining = items(userId).getFirst();
        wishlistService.delete(userId, List.of(items(userId).getLast().id()));

        assertThat(login()).isEqualTo(userId);

        assertThat(items(userId)).containsExactly(remaining);
        assertThat(count("terms_agreements")).isEqualTo(2);
    }

    @Test
    @DisplayName("예시 상품을 모두 지우고 다시 로그인하면 다시 담긴다")
    void login_emptyWishlist_isRefilled() {
        Long userId = login();
        wishlistService.delete(
                userId, items(userId).stream().map(WishlistItemResponse::id).toList());
        assertThat(items(userId)).isEmpty();

        assertThat(login()).isEqualTo(userId);

        assertThat(items(userId)).hasSize(2);
    }

    @Test
    @DisplayName("탈퇴하고 다시 로그인하면 새 데모 회원과 예시 상품이 생긴다")
    void login_afterWithdrawal_createsNewUser() {
        Long oldUserId = login();
        assertThat(withdrawalService.withdraw(oldUserId, null).isAppleUnlinkFailed()).isFalse();
        assertThat(count("users")).isZero();

        Long userId = login();

        assertThat(userId).isNotEqualTo(oldUserId);
        assertThat(demoUserIds()).containsExactly(userId);
        assertThat(items(userId)).hasSize(2);
    }

    @Test
    @DisplayName("예시 상품을 담지 못하면 회원과 약관 동의도 남지 않는다")
    void login_itemsFail_rollsBackEverything() {
        jdbc.execute(
                "alter table wishlist_items add constraint ck_test check (sale_price < 0) not"
                        + " valid");
        try {
            assertThatThrownBy(this::login).isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            jdbc.execute("alter table wishlist_items drop constraint ck_test");
        }

        assertThat(count("users")).isZero();
        assertThat(count("terms_agreements")).isZero();
        assertThat(count("products")).isZero();
    }

    @Test
    @DisplayName("데모 회원은 DB에서도 둘이 될 수 없고, 일반 회원은 여럿이어도 된다")
    void users_secondDemoUser_isRejected() {
        login();
        createOrdinaryUser();
        createOrdinaryUser();

        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "insert into users (is_demo, created_at, updated_at)"
                                                + " values (true, now(), now())"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("비밀번호가 틀리면 A008이고, 틀린 횟수는 오류 응답과 상관없이 저장된다")
    void login_wrongPassword_countsFailure() {
        assertErrorCode(() -> login(WRONG_PASSWORD), ErrorCode.INVALID_DEMO_CREDENTIALS);
        assertErrorCode(() -> login(WRONG_PASSWORD), ErrorCode.INVALID_DEMO_CREDENTIALS);

        assertThat(failedCount()).isEqualTo(2);
        assertThat(count("users")).isZero();
    }

    @Test
    @DisplayName("아이디가 틀리면 비밀번호가 맞아도 A008이고, 몇 번을 틀려도 세지 않아 잠기지 않는다")
    void login_wrongId_isNotCounted() {
        for (int i = 0; i < 11; i++) {
            assertErrorCode(() -> login(WRONG_ID), ErrorCode.INVALID_DEMO_CREDENTIALS);
        }

        assertThat(failedCount()).isZero();
        assertThat(login()).isNotNull();
    }

    @Test
    @DisplayName("9번 틀린 뒤 맞히면 로그인되고 횟수가 0이 되어, 다시 9번 틀려도 잠기지 않는다")
    void login_success_resetsFailures() {
        failTimes(9);
        login();
        assertThat(failedCount()).isZero();

        failTimes(9);

        assertThat(login()).isNotNull();
    }

    @Test
    @DisplayName("10번 틀리면 맞는 비밀번호도 A009로 거부하고, 10분이 되는 순간 풀린다")
    void login_tenFailures_locksForTenMinutes() {
        failTimes(10);

        assertErrorCode(() -> login(CORRECT), ErrorCode.DEMO_LOGIN_LOCKED);
        clock.advance(Duration.ofMinutes(10).minusMillis(1));
        assertErrorCode(() -> login(CORRECT), ErrorCode.DEMO_LOGIN_LOCKED);

        clock.advance(Duration.ofMillis(1));
        assertThat(login()).isNotNull();
    }

    @Test
    @DisplayName("잠긴 동안 틀려도 잠금이 길어지지 않고, 풀린 뒤에는 다시 10번을 틀려야 잠긴다")
    void login_failuresWhileLocked_doNotExtendLock() {
        failTimes(10);
        clock.advance(Duration.ofMinutes(9));
        assertErrorCode(() -> login(WRONG_PASSWORD), ErrorCode.DEMO_LOGIN_LOCKED);
        clock.advance(Duration.ofMinutes(1));

        failTimes(10);

        assertErrorCode(() -> login(CORRECT), ErrorCode.DEMO_LOGIN_LOCKED);
    }

    private void failTimes(int times) {
        for (int i = 0; i < times; i++) {
            assertErrorCode(() -> login(WRONG_PASSWORD), ErrorCode.INVALID_DEMO_CREDENTIALS);
        }
    }

    private Long login() {
        return login(CORRECT);
    }

    private Long login(DemoLoginRequest request) {
        TokenResponse tokens = demoLoginService.login(request);
        return Long.valueOf(jwtDecoder.decode(tokens.accessToken()).getSubject());
    }

    private List<WishlistItemResponse> items(Long userId) {
        return wishlistService.getItems(userId).items();
    }

    private void createOrdinaryUser() {
        jdbc.update("insert into users (created_at, updated_at) values (now(), now())");
    }

    private List<Long> demoUserIds() {
        return jdbc.queryForList("select id from users where is_demo", Long.class);
    }

    private Integer failedCount() {
        return jdbc.queryForObject("select failed_count from demo_login_lock", Integer.class);
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private static void assertErrorCode(ThrowingCallable request, ErrorCode expected) {
        assertThatThrownBy(request)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    @ImportAutoConfiguration(ValidationAutoConfiguration.class)
    @ComponentScan(
            basePackageClasses = {
                TokenService.class,
                TermsService.class,
                WithdrawalService.class,
                WishlistService.class,
                OwnedCouponService.class,
                CartCouponService.class,
                SavedCombinationService.class,
                PurchaseService.class,
                ProductService.class,
                UserDeviceService.class
            })
    static class Services {}
}
