package com.salect.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.salect.auth.domain.SocialProvider;
import com.salect.auth.dto.LoginStatus;
import com.salect.auth.dto.SignupRequest;
import com.salect.auth.dto.SocialLoginRequest;
import com.salect.auth.dto.SocialLoginResponse;
import com.salect.auth.dto.TokenResponse;
import com.salect.auth.service.SignupService;
import com.salect.auth.service.SocialLoginService;
import com.salect.auth.service.TokenService;
import com.salect.combination.service.SavedCombinationService;
import com.salect.coupon.dto.OwnedCouponRequest;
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
import com.salect.support.ServiceDbTest;
import com.salect.terms.domain.TermsType;
import com.salect.terms.dto.TermsAgreementRequest;
import com.salect.terms.service.TermsService;
import com.salect.user.dto.WithdrawalResponse;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.service.WishlistService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 탈퇴로 무엇이 지워지고 남는지를 실제 PostgreSQL에서 확인한다. 카카오·애플 호출만 대신한다. */
@ServiceDbTest
@Import({WithdrawalServiceTest.Services.class, JwtConfig.class})
class WithdrawalServiceTest {

    private static final String KAKAO_USER_ID = "1001";
    private static final String OTHER_KAKAO_USER_ID = "2002";
    private static final String APPLE_USER_ID = "001234.abcdef.0123";
    private static final List<String> USER_TABLES =
            List.of("users", "social_accounts", "terms_agreements", "refresh_tokens");

    @Autowired private WithdrawalService withdrawalService;
    @Autowired private SocialLoginService socialLoginService;
    @Autowired private SignupService signupService;
    @Autowired private TokenService tokenService;
    @Autowired private WishlistService wishlistService;
    @Autowired private OwnedCouponService ownedCouponService;
    @Autowired private UserDeviceService userDeviceService;
    @Autowired private JwtDecoder jwtDecoder;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private SocialIdTokenVerifier idTokenVerifier;
    @MockitoBean private SocialUnlinker unlinker;
    @MockitoBean private SocialAuthorizationRevoker revoker;

    @BeforeEach
    void setUp() {
        // ID 토큰 자리에 카카오 회원번호를 그대로 넣어 쓴다
        given(idTokenVerifier.verify(anyString(), any()))
                .willAnswer(invocation -> invocation.getArgument(0));
        given(unlinker.unlink(KAKAO_USER_ID)).willReturn(true);
    }

    @Test
    @DisplayName("탈퇴하면 회원과 연결된 행과 남은 가입 대기표가 모두 지워지고 재시도 대상은 없다")
    void withdraw_connectedUser_deletesEverything() {
        String unusedTicket = login(KAKAO_USER_ID).signupToken();
        Long userId = signUp(KAKAO_USER_ID);
        login(KAKAO_USER_ID);
        assertThat(unusedTicket).isNotNull();
        assertThat(count("signup_tickets")).isEqualTo(1);

        withdrawalService.withdraw(userId, null);

        assertThat(USER_TABLES).allSatisfy(table -> assertThat(count(table)).as(table).isZero());
        assertThat(count("signup_tickets")).isZero();
        assertThat(count("social_unlink_tasks")).isZero();
        then(unlinker).should().unlink(KAKAO_USER_ID);
    }

    @Test
    @DisplayName("다른 회원의 데이터와 가입 대기표는 그대로다")
    void withdraw_keepsOtherUsers() {
        login(OTHER_KAKAO_USER_ID);
        signUp(OTHER_KAKAO_USER_ID);
        Long userId = signUp(KAKAO_USER_ID);

        withdrawalService.withdraw(userId, null);

        assertThat(count("users")).isEqualTo(1);
        assertThat(jdbc.queryForList("select provider_user_id from social_accounts", String.class))
                .containsExactly(OTHER_KAKAO_USER_ID);
        assertThat(count("terms_agreements")).isEqualTo(2);
        assertThat(count("refresh_tokens")).isEqualTo(1);
        assertThat(count("signup_tickets")).isEqualTo(1);
    }

    @Test
    @DisplayName("탈퇴하면 내 위시리스트만 지워지고, 공용 상품과 가격 기록은 남는다")
    void withdraw_withWishlist_keepsProductsAndPriceRecords() {
        Long userId = signUp(KAKAO_USER_ID);
        Long otherUserId = signUp(OTHER_KAKAO_USER_ID);
        addToWishlist(userId);
        addToWishlist(otherUserId);

        withdrawalService.withdraw(userId, null);

        assertThat(jdbc.queryForList("select user_id from wishlist_items", Long.class))
                .containsExactly(otherUserId);
        assertThat(count("products")).isEqualTo(1);
        assertThat(count("price_records")).isEqualTo(1);
    }

    @Test
    @DisplayName("탈퇴하면 내 기기만 지워지고 다른 회원의 기기는 남는다")
    void withdraw_withDevices_deletesOnlyOwn() {
        Long userId = signUp(KAKAO_USER_ID);
        Long otherUserId = signUp(OTHER_KAKAO_USER_ID);
        userDeviceService.register(userId, "phone");
        userDeviceService.register(userId, "tablet");
        userDeviceService.register(otherUserId, "others-phone");

        withdrawalService.withdraw(userId, null);

        assertThat(jdbc.queryForList("select fid from user_devices", String.class))
                .containsExactly("others-phone");
    }

    @Test
    @DisplayName("탈퇴하면 내 쿠폰만 만료된 것까지 모두 지워진다")
    void withdraw_withOwnedCoupons_deletesOwnOnly() {
        Long userId = signUp(KAKAO_USER_ID);
        Long otherUserId = signUp(OTHER_KAKAO_USER_ID);
        LocalDate today = LocalDate.now();
        addCoupon(userId, today.plusDays(7));
        addCoupon(userId, today.minusDays(7));
        addCoupon(otherUserId, today.plusDays(7));

        withdrawalService.withdraw(userId, null);

        assertThat(jdbc.queryForList("select user_id from owned_coupons", Long.class))
                .containsExactly(otherUserId);
    }

    @Test
    @DisplayName("카카오 연결을 끊지 못해도 회원은 지우고 재시도 대상 1건을 남기며, 애플 실패로 알리지 않는다")
    void withdraw_unlinkFailed_savesTask() {
        Long userId = signUp(KAKAO_USER_ID);
        given(unlinker.unlink(KAKAO_USER_ID)).willReturn(false);

        WithdrawalResponse response = withdrawalService.withdraw(userId, null);

        assertThat(response.isAppleUnlinkFailed()).isFalse();
        assertThat(count("users")).isZero();
        assertThat(jdbc.queryForList("select provider, provider_user_id from social_unlink_tasks"))
                .containsExactly(Map.of("provider", "KAKAO", "provider_user_id", KAKAO_USER_ID));
    }

    @Test
    @DisplayName("이미 탈퇴한 회원이면 카카오·애플을 부르지 않고 조용히 끝난다")
    void withdraw_alreadyWithdrawn_doesNothing() {
        WithdrawalResponse response = withdrawalService.withdraw(999L, null);

        assertThat(response.isAppleUnlinkFailed()).isFalse();
        then(revoker).should(never()).revoke(any(), any());
        then(unlinker).should(never()).unlink(any());
        assertThat(count("social_unlink_tasks")).isZero();
    }

    @Test
    @DisplayName("DB 삭제가 실패하면 전부 되돌려지고 다시 탈퇴할 수 있다")
    void withdraw_deleteFails_rollsBackAndCanRetry() {
        login(KAKAO_USER_ID);
        Long userId = signUp(KAKAO_USER_ID);
        given(unlinker.unlink(KAKAO_USER_ID)).willReturn(false);
        // 회원 행을 지우는 마지막 단계에서 외래 키 위반이 나게 한다
        jdbc.execute("create table delete_blocker (user_id bigint references users (id))");
        try {
            jdbc.update("insert into delete_blocker values (?)", userId);

            assertThatThrownBy(() -> withdrawalService.withdraw(userId, null))
                    .isInstanceOf(DataIntegrityViolationException.class);

            assertThat(count("users")).isEqualTo(1);
            assertThat(count("social_accounts")).isEqualTo(1);
            assertThat(count("terms_agreements")).isEqualTo(2);
            assertThat(count("refresh_tokens")).isEqualTo(1);
            assertThat(count("signup_tickets")).isEqualTo(1);
            assertThat(count("social_unlink_tasks")).isZero();
        } finally {
            jdbc.execute("drop table delete_blocker");
        }

        withdrawalService.withdraw(userId, null);

        assertThat(count("users")).isZero();
        assertThat(count("social_unlink_tasks")).isEqualTo(1);
    }

    @Test
    @DisplayName("탈퇴하면 이전 Refresh Token은 A004이고, 같은 계정으로 로그인하면 신규 가입 흐름이다")
    void withdraw_thenRefreshAndLogin_areTreatedAsNew() {
        Long userId = signUp(KAKAO_USER_ID);
        String refreshToken = login(KAKAO_USER_ID).tokens().refreshToken();

        withdrawalService.withdraw(userId, null);

        assertThatThrownBy(() -> tokenService.refresh(refreshToken))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.INVALID_REFRESH_TOKEN));
        assertThat(login(KAKAO_USER_ID).status()).isEqualTo(LoginStatus.SIGNUP_REQUIRED);
    }

    @Test
    @DisplayName("같은 계정으로 다시 가입하면 새 회원이고, 그 계정의 재시도 대상만 지워진다")
    void signup_afterWithdrawal_clearsOwnTask() {
        Long firstUserId = signUp(KAKAO_USER_ID);
        Long otherUserId = signUp(OTHER_KAKAO_USER_ID);
        given(unlinker.unlink(anyString())).willReturn(false);
        withdrawalService.withdraw(firstUserId, null);
        withdrawalService.withdraw(otherUserId, null);
        assertThat(count("social_unlink_tasks")).isEqualTo(2);

        Long secondUserId = signUp(KAKAO_USER_ID);

        assertThat(secondUserId).isNotEqualTo(firstUserId);
        assertThat(
                        jdbc.queryForList(
                                "select provider_user_id from social_unlink_tasks", String.class))
                .containsExactly(OTHER_KAKAO_USER_ID);
    }

    @Test
    @DisplayName("애플 회원이 탈퇴하면 트랜잭션 밖에서 인가 코드로 연결을 끊고, 데이터를 모두 지우며 재시도 대상은 없다")
    void withdraw_appleUser_revokesAndDeletesEverything() {
        Long userId = signUp(SocialProvider.APPLE, APPLE_USER_ID);
        AtomicBoolean inTransaction = new AtomicBoolean(true);
        given(revoker.revoke(APPLE_USER_ID, "code"))
                .willAnswer(
                        invocation -> {
                            inTransaction.set(
                                    TransactionSynchronizationManager.isActualTransactionActive());
                            return true;
                        });

        WithdrawalResponse response = withdrawalService.withdraw(userId, "code");

        assertThat(response.isAppleUnlinkFailed()).isFalse();
        then(revoker).should().revoke(APPLE_USER_ID, "code");
        then(unlinker).should(never()).unlink(any());
        assertThat(inTransaction).isFalse();
        assertThat(USER_TABLES).allSatisfy(table -> assertThat(count(table)).as(table).isZero());
        assertThat(count("social_unlink_tasks")).isZero();
    }

    @Test
    @DisplayName("애플 연결을 끊지 못하면 실패로 알리고, 데이터는 모두 지우며 재시도 대상은 남기지 않는다")
    void withdraw_appleRevokeFailed_reportsFailureWithoutTask() {
        Long userId = signUp(SocialProvider.APPLE, APPLE_USER_ID);
        given(revoker.revoke(APPLE_USER_ID, "code")).willReturn(false);

        WithdrawalResponse response = withdrawalService.withdraw(userId, "code");

        assertThat(response.isAppleUnlinkFailed()).isTrue();
        assertThat(USER_TABLES).allSatisfy(table -> assertThat(count(table)).as(table).isZero());
        assertThat(count("social_unlink_tasks")).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("애플과 카카오가 모두 연결된 회원이면 애플 결과만 알리고, 재시도 대상은 카카오만 남긴다")
    void withdraw_bothProviders_reportsAppleResultOnly(boolean isAppleRevoked) {
        Long userId = signUp(KAKAO_USER_ID);
        jdbc.update(
                "insert into social_accounts"
                        + " (user_id, provider, provider_user_id, created_at, updated_at)"
                        + " values (?, 'APPLE', ?, now(), now())",
                userId,
                APPLE_USER_ID);
        given(unlinker.unlink(KAKAO_USER_ID)).willReturn(false);
        given(revoker.revoke(APPLE_USER_ID, "code")).willReturn(isAppleRevoked);

        WithdrawalResponse response = withdrawalService.withdraw(userId, "code");

        assertThat(response.isAppleUnlinkFailed()).isEqualTo(!isAppleRevoked);
        assertThat(count("users")).isZero();
        assertThat(jdbc.queryForList("select provider, provider_user_id from social_unlink_tasks"))
                .containsExactly(Map.of("provider", "KAKAO", "provider_user_id", KAKAO_USER_ID));
    }

    @Test
    @DisplayName("카카오 회원이 인가 코드를 보내도 무시하고 카카오 연결만 끊는다")
    void withdraw_kakaoUserWithCode_ignoresCode() {
        Long userId = signUp(KAKAO_USER_ID);

        withdrawalService.withdraw(userId, "code");

        then(unlinker).should().unlink(KAKAO_USER_ID);
        then(revoker).should(never()).revoke(any(), any());
    }

    private SocialLoginResponse login(String kakaoUserId) {
        return login(SocialProvider.KAKAO, kakaoUserId);
    }

    private SocialLoginResponse login(SocialProvider provider, String providerUserId) {
        return socialLoginService.login(new SocialLoginRequest(provider, providerUserId, "nonce"));
    }

    private Long signUp(String kakaoUserId) {
        return signUp(SocialProvider.KAKAO, kakaoUserId);
    }

    private Long signUp(SocialProvider provider, String providerUserId) {
        TokenResponse tokens =
                signupService.signup(
                        new SignupRequest(
                                login(provider, providerUserId).signupToken(),
                                List.of(
                                        new TermsAgreementRequest(TermsType.SERVICE, "1"),
                                        new TermsAgreementRequest(TermsType.AGE_OVER_14, "1")),
                                null));
        return Long.valueOf(jwtDecoder.decode(tokens.accessToken()).getSubject());
    }

    private void addToWishlist(Long userId) {
        wishlistService.add(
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

    private void addCoupon(Long userId, LocalDate validUntil) {
        ownedCouponService.add(
                userId, new OwnedCouponRequest("카드 할인", 5_000, null, null, null, null, validUntil));
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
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
