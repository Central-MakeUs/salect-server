package com.salect.combination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.auth.service.SocialAccountService;
import com.salect.event.domain.CartCoupon;
import com.salect.event.service.CartCouponService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.product.service.ProductService;
import com.salect.support.ServiceDbTest;
import com.salect.terms.service.TermsService;
import com.salect.user.service.UserService;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.service.WishlistService;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** 추천에 쓰는 예산, 상품, 쿠폰을 실제 PostgreSQL에서 읽는다. */
@ServiceDbTest
@Import({
    CombinationInputReader.class,
    CartCouponService.class,
    UserService.class,
    CombinationInputReaderTest.Services.class
})
class CombinationInputReaderTest {

    private static final Instant NOW = Instant.parse("2026-12-25T13:00:00Z");

    @Autowired private CombinationInputReader inputReader;
    @Autowired private JdbcTemplate jdbc;
    // UserService의 다른 기능에만 쓰인다
    @MockitoBean private SocialAccountService socialAccountService;
    @MockitoBean private TermsService termsService;

    private Long userId;

    @BeforeEach
    void setUp() {
        jdbc.update("truncate events restart identity cascade");
        userId = createUser(300_000);
    }

    @Test
    @DisplayName("본인의 예산과 상품만 읽고 고정 상품이 앞에 온다")
    void read_returnsOwnBudgetAndItems() {
        Long otherUserId = createUser(null);
        addItem(userId, "Hoodie", false);
        addItem(userId, "Cap", true);
        addItem(otherUserId, "Bag", true);

        CombinationInput input = inputReader.read(userId, NOW);

        assertThat(input.budget()).isEqualTo(300_000);
        assertThat(input.items())
                .extracting(WishlistItemResponse::name)
                .containsExactly("Cap", "Hoodie");
        assertThat(inputReader.read(otherUserId, NOW).budget()).isNull();
    }

    @Test
    @DisplayName("쿠폰은 유효 기간의 시작과 끝 시각을 포함해 지금 쓸 수 있는 것만 등록한 순서로 읽는다")
    void read_coupons_areValidNow() {
        // 행사는 이미 끝났지만 쿠폰의 유효 기간만 본다
        jdbc.update(
                "insert into events (code, name, starts_at, ends_at, created_at, updated_at)"
                        + " values ('sample', '예시 행사', '2026-12-01T00:00:00Z',"
                        + " '2026-12-02T00:00:00Z', now(), now())");
        addCoupon("starts-now", "2026-12-25T13:00:00Z", "2026-12-26T00:00:00Z");
        addCoupon("starts-later", "2026-12-25T13:00:01Z", "2026-12-26T00:00:00Z");
        addCoupon("ends-now", "2026-12-24T00:00:00Z", "2026-12-25T13:00:00Z");
        addCoupon("ended", "2026-12-24T00:00:00Z", "2026-12-25T12:59:59Z");

        assertThat(inputReader.read(userId, NOW).coupons())
                .extracting(CartCoupon::getCode)
                .containsExactly("starts-now", "ends-now");
    }

    @Test
    @DisplayName("탈퇴한 회원이면 A001이다")
    void read_withdrawnUser_isUnauthorized() {
        assertThatThrownBy(() -> inputReader.read(userId + 1, NOW))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
    }

    private Long createUser(Integer budget) {
        return jdbc.queryForObject(
                "insert into users (budget, is_demo, created_at, updated_at)"
                        + " values (?, false, now(), now()) returning id",
                Long.class,
                budget);
    }

    private void addItem(Long ownerId, String name, boolean isMustBuy) {
        Long productId =
                jdbc.queryForObject(
                        "insert into products (brand, name, price_group_key, created_at, updated_at)"
                                + " values ('브랜드', ?, ?, now(), now()) returning id",
                        Long.class,
                        name,
                        name);
        jdbc.update(
                "insert into wishlist_items (user_id, product_id, category, sale_price, priced_at,"
                        + " added_at, is_must_buy, created_at, updated_at)"
                        + " values (?, ?, 'TOP', 10000, now(), now(), ?, now(), now())",
                ownerId,
                productId,
                isMustBuy);
    }

    private void addCoupon(String code, String validFrom, String validUntil) {
        jdbc.update(
                "insert into cart_coupons (event_id, code, discount_amount, is_stackable,"
                        + " valid_from, valid_until, collected_at, created_at, updated_at)"
                        + " values (1, ?, 1000, true, ?::timestamptz, ?::timestamptz,"
                        + " now(), now(), now())",
                code,
                validFrom,
                validUntil);
    }

    @ComponentScan(basePackageClasses = {WishlistService.class, ProductService.class})
    static class Services {}
}
