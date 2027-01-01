package com.salect.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import com.salect.auth.domain.SocialProvider;
import com.salect.auth.dto.LoginStatus;
import com.salect.auth.dto.SignupRequest;
import com.salect.auth.dto.SocialLoginRequest;
import com.salect.auth.dto.SocialLoginResponse;
import com.salect.auth.service.LogoutService;
import com.salect.auth.service.SignupService;
import com.salect.auth.service.SocialLoginService;
import com.salect.auth.service.TokenService;
import com.salect.combination.domain.SavedCombinationKind;
import com.salect.combination.service.SavedCombinationService;
import com.salect.coupon.dto.OwnedCouponRequest;
import com.salect.coupon.dto.OwnedCouponResponse;
import com.salect.coupon.service.OwnedCouponService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.JwtConfig;
import com.salect.global.security.SocialAuthorizationRevoker;
import com.salect.global.security.SocialIdTokenVerifier;
import com.salect.global.security.SocialUnlinker;
import com.salect.notification.service.UserDeviceService;
import com.salect.purchase.domain.PurchaseAnswer;
import com.salect.purchase.dto.PurchaseUpdateRequest;
import com.salect.purchase.service.PurchaseResult;
import com.salect.purchase.service.PurchaseService;
import com.salect.support.Concurrently;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.service.WishlistService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/** 탈퇴와 다른 요청이 겹치는 순서를 고정해, 오류와 교착 없이 끝나고 탈퇴한 회원의 토큰이 남지 않는지 확인한다. */
@ServiceDbTest
@Import({WithdrawalServiceTest.Services.class, JwtConfig.class})
class WithdrawalConcurrencyTest {

    private static final String KAKAO_USER_ID = "1001";
    private static final String FID = "phone";
    private static final OwnedCouponRequest COUPON =
            new OwnedCouponRequest(
                    "카드 할인", 5_000, null, null, null, null, LocalDate.of(2027, 1, 15));

    /** 다른 요청이 들어온 때의 탈퇴 진행 상태. */
    enum Progress {
        USER_LOCKED,
        DELETED_NOT_COMMITTED
    }

    @Autowired private WithdrawalService withdrawalService;
    @Autowired private UserDeletionService userDeletionService;
    @Autowired private SocialLoginService socialLoginService;
    @Autowired private SignupService signupService;
    @Autowired private TokenService tokenService;
    @Autowired private WishlistService wishlistService;
    @Autowired private OwnedCouponService ownedCouponService;
    @Autowired private SavedCombinationService savedCombinationService;
    @Autowired private PurchaseService purchaseService;
    @Autowired private UserService userService;
    @Autowired private LogoutService logoutService;
    @Autowired private UserDeviceService userDeviceService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactionTemplate;
    @MockitoBean private SocialIdTokenVerifier idTokenVerifier;
    @MockitoBean private SocialUnlinker unlinker;
    @MockitoBean private SocialAuthorizationRevoker revoker;

    private Long userId;

    @BeforeEach
    void setUp() {
        given(idTokenVerifier.verify(any(), any())).willReturn(KAKAO_USER_ID);
        userId =
                jdbc.queryForObject(
                        "insert into users (created_at, updated_at) values (now(), now())"
                                + " returning id",
                        Long.class);
        jdbc.update(
                "insert into social_accounts"
                        + " (user_id, provider, provider_user_id, created_at, updated_at)"
                        + " values (?, 'KAKAO', ?, now(), now())",
                userId,
                KAKAO_USER_ID);
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 재발급은 기다렸다가 A004로 끝난다")
    void refresh_duringWithdrawal_isInvalidToken(Progress progress) throws Exception {
        String token = tokenService.issue(userId).refreshToken();

        Object result = runDuringDeletion(progress, () -> tokenService.refresh(token));

        assertErrorCode(result, ErrorCode.INVALID_REFRESH_TOKEN);
        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 로그인은 기다렸다가 신규 가입 흐름으로 끝난다")
    void login_duringWithdrawal_requiresSignup(Progress progress) throws Exception {
        Object result = runDuringDeletion(progress, this::login);

        assertThat(result)
                .isInstanceOfSatisfying(
                        SocialLoginResponse.class,
                        response -> {
                            assertThat(response.status()).isEqualTo(LoginStatus.SIGNUP_REQUIRED);
                            assertThat(response.signupToken()).isNotNull();
                        });
        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 로그아웃은 오류 없이 끝난다")
    void logout_duringWithdrawal_succeeds(Progress progress) throws Exception {
        String token = tokenService.issue(userId).refreshToken();

        Object result =
                runDuringDeletion(
                        progress,
                        () -> {
                            tokenService.logout(userId, token);
                            return "done";
                        });

        assertThat(result).isEqualTo("done");
        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 다시 탈퇴해도 오류 없이 끝나고 재시도 대상이 늘지 않는다")
    void withdraw_duringWithdrawal_succeeds(Progress progress) throws Exception {
        Object result =
                runDuringDeletion(
                        progress,
                        () -> {
                            withdrawalService.withdraw(userId, null);
                            return "done";
                        });

        assertThat(result).isEqualTo("done");
        assertNothingLeft();
        assertThat(count("social_unlink_tasks")).isZero();
    }

    @Test
    @DisplayName("탈퇴가 커밋되기 전에 이전 가입 대기표로 가입하면 기다렸다가 A006으로 끝난다")
    void signup_oldTicketDuringWithdrawal_isInvalidTicket() throws Exception {
        String ticket = ticketIssuedBeforeSignup();

        Object result =
                runDuringDeletion(
                        Progress.DELETED_NOT_COMMITTED,
                        () -> signupService.signup(new SignupRequest(ticket, List.of(), null)));

        assertErrorCode(result, ErrorCode.INVALID_SIGNUP_TOKEN);
        assertNothingLeft();
    }

    @Test
    @DisplayName("재발급이 커밋되기 전에 탈퇴하면, 막 발급된 토큰까지 지워진다")
    void withdraw_duringRefresh_leavesNoToken() throws Exception {
        String token = tokenService.issue(userId).refreshToken();

        withdrawBeforeCommitOf(() -> tokenService.refresh(token));

        assertNothingLeft();
    }

    @Test
    @DisplayName("로그인이 커밋되기 전에 탈퇴하면, 막 발급된 토큰까지 지워진다")
    void withdraw_duringLogin_leavesNoToken() throws Exception {
        withdrawBeforeCommitOf(this::login);

        assertNothingLeft();
    }

    @Test
    @DisplayName("이전 가입 대기표로 가입하는 중이면, 탈퇴는 소셜 계정을 건드리지 않고 대기표부터 기다린다")
    void withdraw_duringSignupWithOldTicket_waitsForTicketFirst() throws Exception {
        ticketIssuedBeforeSignup();

        CompletableFuture<Object> withdrawal =
                transactionTemplate.execute(
                        status -> {
                            jdbc.queryForList("select id from signup_tickets for update");
                            CompletableFuture<Object> started = start(this::withdraw);
                            assertBlocked(started);
                            // 탈퇴가 이 행을 먼저 잡았다면 가입과 서로 기다리게 된다
                            jdbc.queryForList("select id from social_accounts for update nowait");
                            return started;
                        });

        assertThat(withdrawal.get(10, TimeUnit.SECONDS)).isEqualTo("done");
        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 담기는 기다렸다가 A001로 끝나고 아무것도 남기지 않는다")
    void addToWishlist_duringWithdrawal_isUnauthorized(Progress progress) throws Exception {
        Object result = runDuringDeletion(progress, this::addToWishlist);

        assertErrorCode(result, ErrorCode.UNAUTHORIZED);
        assertNothingLeft();
        assertThat(count("price_records")).isZero();
    }

    @Test
    @DisplayName("담기가 커밋되기 전에 탈퇴하면, 막 담긴 상품까지 지워지고 가격 기록은 남는다")
    void withdraw_duringAddToWishlist_leavesNoItem() throws Exception {
        withdrawBeforeCommitOf(this::addToWishlist);

        assertNothingLeft();
        assertThat(count("price_records")).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 가격 확인은 기다렸다가 W001로 끝나고 기록하지 않는다")
    void confirmPrice_duringWithdrawal_isNotFound(Progress progress) throws Exception {
        Long itemId = addWaitingItem();

        Object result =
                runDuringDeletion(
                        progress, () -> wishlistService.confirmPrice(userId, itemId, 50_000));

        assertErrorCode(result, ErrorCode.WISHLIST_ITEM_NOT_FOUND);
        assertNothingLeft();
        assertThat(count("price_records")).isZero();
    }

    @Test
    @DisplayName("가격 확인이 커밋되기 전에 탈퇴하면 상품은 지워지고 확인한 가격은 남는다")
    void withdraw_duringConfirmPrice_keepsRecord() throws Exception {
        Long itemId = addWaitingItem();

        withdrawBeforeCommitOf(() -> wishlistService.confirmPrice(userId, itemId, 50_000));

        assertNothingLeft();
        assertThat(count("price_records where source = 'USER_CONFIRMED'")).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 예산 저장은 기다렸다가 A001로 끝난다")
    void changeBudget_duringWithdrawal_isUnauthorized(Progress progress) throws Exception {
        Object result =
                runDuringDeletion(progress, () -> userService.changeBudget(userId, 300_000));

        assertErrorCode(result, ErrorCode.UNAUTHORIZED);
        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 등급 저장은 기다렸다가 A001로 끝난다")
    void changeMusinsaGrade_duringWithdrawal_isUnauthorized(Progress progress) throws Exception {
        Object result =
                runDuringDeletion(progress, () -> userService.changeMusinsaGrade(userId, 3));

        assertErrorCode(result, ErrorCode.UNAUTHORIZED);
        assertNothingLeft();
    }

    @Test
    @DisplayName("예산 저장이 커밋되기 전에 탈퇴해도 오류 없이 모두 지워진다")
    void withdraw_duringChangeBudget_leavesNothing() throws Exception {
        withdrawBeforeCommitOf(() -> userService.changeBudget(userId, 300_000));

        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 기기 등록은 기다렸다가 A001로 끝나고 기기를 남기지 않는다")
    void registerDevice_duringWithdrawal_isUnauthorized(Progress progress) throws Exception {
        Object result = runDuringDeletion(progress, () -> registerDevice(userId));

        assertErrorCode(result, ErrorCode.UNAUTHORIZED);
        assertNothingLeft();
    }

    @Test
    @DisplayName("기기 등록이 커밋되기 전에 탈퇴하면, 막 등록된 기기까지 지워진다")
    void withdraw_duringRegisterDevice_leavesNoDevice() throws Exception {
        withdrawBeforeCommitOf(() -> registerDevice(userId));

        assertNothingLeft();
    }

    @Test
    @DisplayName("내 기기가 다른 회원에게 옮겨지는 중에 탈퇴하면, 옮겨진 기기는 남는다")
    void withdraw_whileDeviceMovesToOtherUser_keepsMovedDevice() throws Exception {
        registerDevice(userId);
        Long otherUserId =
                jdbc.queryForObject(
                        "insert into users (created_at, updated_at) values (now(), now())"
                                + " returning id",
                        Long.class);

        withdrawBeforeCommitOf(() -> registerDevice(otherUserId));

        assertThat(jdbc.queryForList("select id from users", Long.class))
                .containsExactly(otherUserId);
        assertThat(jdbc.queryForList("select user_id from user_devices", Long.class))
                .containsExactly(otherUserId);
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 기기를 함께 지우는 로그아웃은 오류 없이 끝난다")
    void logoutWithDevice_duringWithdrawal_succeeds(Progress progress) throws Exception {
        String token = tokenService.issue(userId).refreshToken();
        registerDevice(userId);

        Object result =
                runDuringDeletion(
                        progress,
                        () -> {
                            logoutService.logout(userId, token, FID);
                            return "done";
                        });

        assertThat(result).isEqualTo("done");
        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 알림 설정 저장은 기다렸다가 A001로 끝난다")
    void changeNotificationSettings_duringWithdrawal_isUnauthorized(Progress progress)
            throws Exception {
        Object result =
                runDuringDeletion(
                        progress,
                        () -> userService.changeNotificationSettings(userId, false, false, true));

        assertErrorCode(result, ErrorCode.UNAUTHORIZED);
        assertNothingLeft();
    }

    @Test
    @DisplayName("혜택 알림 동의가 커밋되기 전에 탈퇴하면, 막 남긴 동의 기록까지 지워진다")
    void withdraw_duringBenefitConsent_leavesNoAgreement() throws Exception {
        withdrawBeforeCommitOf(
                () -> userService.changeNotificationSettings(userId, true, true, true));

        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 쿠폰 추가는 기다렸다가 A001로 끝난다")
    void addCoupon_duringWithdrawal_isUnauthorized(Progress progress) throws Exception {
        Object result = runDuringDeletion(progress, this::addCoupon);

        assertErrorCode(result, ErrorCode.UNAUTHORIZED);
        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 쿠폰 수정은 기다렸다가 P001로 끝난다")
    void updateCoupon_duringWithdrawal_isNotFound(Progress progress) throws Exception {
        Long couponId = addCoupon().id();

        Object result =
                runDuringDeletion(
                        progress, () -> ownedCouponService.update(userId, couponId, COUPON));

        assertErrorCode(result, ErrorCode.OWNED_COUPON_NOT_FOUND);
        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 쿠폰 삭제는 기다렸다가 오류 없이 끝난다")
    void deleteCoupons_duringWithdrawal_succeeds(Progress progress) throws Exception {
        Long couponId = addCoupon().id();

        Object result =
                runDuringDeletion(
                        progress,
                        () -> {
                            ownedCouponService.delete(userId, List.of(couponId));
                            return "done";
                        });

        assertThat(result).isEqualTo("done");
        assertNothingLeft();
    }

    @Test
    @DisplayName("쿠폰 추가가 커밋되기 전에 탈퇴하면, 막 추가된 쿠폰까지 지워진다")
    void withdraw_duringAddCoupon_leavesNoCoupon() throws Exception {
        withdrawBeforeCommitOf(this::addCoupon);

        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 조합 저장은 기다렸다가 A001로 끝난다")
    void saveCombination_duringWithdrawal_isUnauthorized(Progress progress) throws Exception {
        addToWishlist();

        Object result = runDuringDeletion(progress, () -> saveCombination(1L));

        assertErrorCode(result, ErrorCode.UNAUTHORIZED);
        assertNothingLeft();
    }

    @Test
    @DisplayName("조합 저장이 커밋되기 전에 탈퇴하면, 막 저장된 조합까지 지워진다")
    void withdraw_duringSaveCombination_leavesNoCombination() throws Exception {
        addToWishlist();
        Long itemId = jdbc.queryForObject("select id from wishlist_items", Long.class);

        withdrawBeforeCommitOf(() -> saveCombination(itemId));

        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 구매 기록은 기다렸다가 A001로 끝난다")
    void savePurchase_duringWithdrawal_isUnauthorized(Progress progress) throws Exception {
        addToWishlist();

        Object result = runDuringDeletion(progress, this::savePurchase);

        assertErrorCode(result, ErrorCode.UNAUTHORIZED);
        assertNothingLeft();
    }

    @ParameterizedTest
    @EnumSource(Progress.class)
    @DisplayName("탈퇴하는 중에 온 구매 기록의 답은 기다렸다가 A001로 끝난다")
    void answerPurchase_duringWithdrawal_isUnauthorized(Progress progress) throws Exception {
        addToWishlist();
        Long purchaseId = savePurchase().purchase().id();

        Object result =
                runDuringDeletion(
                        progress,
                        () ->
                                purchaseService.update(
                                        userId,
                                        purchaseId,
                                        new PurchaseUpdateRequest(
                                                PurchaseAnswer.AS_PLANNED, null)));

        assertErrorCode(result, ErrorCode.UNAUTHORIZED);
        assertNothingLeft();
    }

    @Test
    @DisplayName("구매 기록이 커밋되기 전에 탈퇴하면, 막 남긴 기록까지 지워진다")
    void withdraw_duringSavePurchase_leavesNoPurchase() throws Exception {
        addToWishlist();

        withdrawBeforeCommitOf(this::savePurchase);

        assertNothingLeft();
    }

    @RepeatedTest(10)
    @DisplayName("탈퇴 두 건, 재발급, 로그인이 한꺼번에 와도 오류와 남는 토큰이 없다")
    void withdraw_manyConcurrentRequests_leavesNothing() throws Exception {
        String token = tokenService.issue(userId).refreshToken();

        List<Object> results =
                Concurrently.run(
                        this::withdraw,
                        this::withdraw,
                        () -> tokenService.refresh(token),
                        this::login);

        assertThat(results.subList(0, 2)).containsOnly("done");
        if (results.get(2) instanceof Exception) {
            assertErrorCode(results.get(2), ErrorCode.INVALID_REFRESH_TOKEN);
        }
        assertThat(results.get(3)).isInstanceOf(SocialLoginResponse.class);
        assertNothingLeft();
        assertThat(count("social_unlink_tasks")).isEqualTo(1);
    }

    /** 탈퇴 트랜잭션이 progress까지 진행된 상태에서 다른 스레드로 request를 시작하고, 막힌 것을 확인한 뒤 탈퇴를 끝낸다. */
    private Object runDuringDeletion(Progress progress, Callable<Object> request) throws Exception {
        CompletableFuture<Object> other =
                transactionTemplate.execute(
                        status -> {
                            if (progress == Progress.USER_LOCKED) {
                                jdbc.queryForList(
                                        "select id from users where id = ? for update", userId);
                            } else {
                                userDeletionService.delete(userId, List.of());
                            }
                            CompletableFuture<Object> started = start(request);
                            assertBlocked(started);
                            userDeletionService.delete(userId, List.of());
                            return started;
                        });
        return other.get(10, TimeUnit.SECONDS);
    }

    /** request를 처리한 트랜잭션을 열어 둔 채 탈퇴를 시작하고, 막힌 것을 확인한 뒤 커밋한다. */
    private void withdrawBeforeCommitOf(Callable<Object> request) throws Exception {
        CompletableFuture<Object> withdrawal =
                transactionTemplate.execute(
                        status -> {
                            call(request);
                            CompletableFuture<Object> started = start(this::withdraw);
                            assertBlocked(started);
                            return started;
                        });
        assertThat(withdrawal.get(10, TimeUnit.SECONDS)).isEqualTo("done");
    }

    private static CompletableFuture<Object> start(Callable<Object> request) {
        return CompletableFuture.supplyAsync(
                () -> {
                    try {
                        return request.call();
                    } catch (Exception e) {
                        return e;
                    }
                });
    }

    private static Object call(Callable<Object> request) {
        try {
            return request.call();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void assertBlocked(CompletableFuture<Object> started) {
        assertThatThrownBy(() -> started.get(500, TimeUnit.MILLISECONDS))
                .as("앞선 트랜잭션이 끝날 때까지 기다려야 한다")
                .isInstanceOf(TimeoutException.class);
    }

    private Object withdraw() {
        withdrawalService.withdraw(userId, null);
        return "done";
    }

    private SocialLoginResponse login() {
        return socialLoginService.login(
                new SocialLoginRequest(SocialProvider.KAKAO, "id-token", "nonce"));
    }

    private Object registerDevice(Long ownerId) {
        userDeviceService.register(ownerId, FID);
        return "done";
    }

    private Object addToWishlist() {
        return wishlistService.add(
                userId,
                new WishlistAddRequest(
                        List.of(
                                new WishlistAddItemRequest(
                                        "브랜드",
                                        "Hoodie",
                                        null,
                                        null,
                                        50_000,
                                        null,
                                        Instant.now(),
                                        false,
                                        false))));
    }

    private OwnedCouponResponse addCoupon() {
        return ownedCouponService.add(userId, COUPON);
    }

    private Object saveCombination(Long itemId) {
        return savedCombinationService.save(userId, SavedCombinationKind.CUSTOM, List.of(itemId));
    }

    private PurchaseResult savePurchase() {
        Long itemId = jdbc.queryForObject("select max(id) from wishlist_items", Long.class);
        return purchaseService.save(userId, SavedCombinationKind.CUSTOM, List.of(itemId));
    }

    /** 담은 가격이 아직 기록되지 않고 확인을 기다리는 상황을 만든다. */
    private Long addWaitingItem() {
        addToWishlist();
        jdbc.update("delete from price_records");
        return jdbc.queryForObject(
                "update wishlist_items set is_price_check_needed = true returning id", Long.class);
    }

    /** 가입 전에 로그인을 두 번 해서 하나가 남은 상황을 만든다. */
    private String ticketIssuedBeforeSignup() {
        jdbc.update("update social_accounts set provider_user_id = 'hidden'");
        String ticket = login().signupToken();
        jdbc.update("update social_accounts set provider_user_id = ?", KAKAO_USER_ID);
        return ticket;
    }

    private static void assertErrorCode(Object result, ErrorCode expected) {
        assertThat(result)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    private void assertNothingLeft() {
        assertThat(
                        List.of(
                                "users",
                                "social_accounts",
                                "terms_agreements",
                                "refresh_tokens",
                                "wishlist_items",
                                "user_devices",
                                "owned_coupons",
                                "saved_combinations",
                                "saved_combination_items",
                                "purchases",
                                "purchase_items"))
                .allSatisfy(table -> assertThat(count(table)).as(table).isZero());
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
