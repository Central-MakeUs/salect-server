package com.salect.wishlist.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.pricing.domain.CouponSource;
import com.salect.pricing.dto.AppliedCartCouponResponse;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 상품 상세에 안내할 주문 쿠폰을 실제 PostgreSQL의 쿠폰, 등급, 가격으로 고른다. */
@ServiceDbTest
@Import(WishlistServiceTest.Services.class)
class WishlistCartCouponTest {

    private static final Instant NOW = Instant.parse("2026-12-23T03:00:00Z");
    private static final String STARTED = "2026-12-20T00:00:00Z";
    private static final String ENDS_LATER = "2026-12-31T14:59:59Z";

    @Autowired private WishlistPriceRecordService priceRecordService;
    @Autowired private WishlistService wishlistService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagerFactory;

    private Long userId;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
        jdbc.update("truncate events restart identity cascade");
        jdbc.update(
                "insert into events (code, name, starts_at, ends_at, created_at, updated_at)"
                        + " values ('sample', '예시 행사', ?::timestamptz, ?::timestamptz, now(), now())",
                STARTED,
                ENDS_LATER);
        userId = createUser(null);
    }

    @Test
    @DisplayName("행사 쿠폰의 조건과 출처를 그대로 준다")
    void cartCoupon_event_hasAllConditions() {
        addRateCoupon("ten", 50_000, 2, 10, 7_000);
        Long itemId = addItem(60_000, null);

        assertThat(cartCoupon(itemId))
                .isEqualTo(
                        new AppliedCartCouponResponse(
                                CouponSource.EVENT,
                                null,
                                50_000,
                                2,
                                null,
                                10,
                                7_000,
                                Instant.parse(ENDS_LATER),
                                Instant.parse(STARTED)));
    }

    @Test
    @DisplayName("보유 쿠폰은 이름과 만료일의 마지막 시각을 준다")
    void cartCoupon_owned_hasNameAndEndOfDay() {
        addOwnedCoupon(userId, "내 쿠폰", 5_000, "2026-12-23");
        Long itemId = addItem(60_000, null);

        assertThat(cartCoupon(itemId))
                .isEqualTo(
                        new AppliedCartCouponResponse(
                                CouponSource.OWNED,
                                "내 쿠폰",
                                null,
                                null,
                                5_000,
                                null,
                                null,
                                Instant.parse("2026-12-23T14:59:59Z"),
                                null));
    }

    @Test
    @DisplayName("등급과 상품 쿠폰까지 뺀 예상가로 비교하고, 그 예상가는 위시리스트 조회의 값과 같다")
    void cartCoupon_gradeAndProductCoupon_usesExpectedPrice() {
        // 9등급(4%)이고 상품 쿠폰을 쓰면 62,500원이라 예상가는 60,000원이고, 10%는 6,000원이다
        userId = createUser(9);
        addRateCoupon("ten", null, null, 10, null);
        addOwnedCoupon(userId, "6,001원", 6_001, "2026-12-31");
        Long itemId = addItem(70_000, 62_500);

        assertThat(wishlistService.getItems(userId).items().getFirst().expectedPrice())
                .isEqualTo(60_000);
        assertThat(cartCoupon(itemId).name()).isEqualTo("6,001원");

        jdbc.update("update users set musinsa_grade = null where id = ?", userId);

        // 등급이 없으면 예상가가 62,500원이라 10%가 6,250원이다
        assertThat(cartCoupon(itemId).source()).isEqualTo(CouponSource.EVENT);
    }

    @Test
    @DisplayName("가격을 고치면 고친 가격으로 다시 고른다")
    void cartCoupon_priceChanged_picksAgain() {
        addRateCoupon("ten", null, null, 10, null);
        addOwnedCoupon(userId, "내 쿠폰", 5_500, "2026-12-31");
        Long itemId = addItem(60_000, null);
        assertThat(cartCoupon(itemId).source()).isEqualTo(CouponSource.EVENT);

        wishlistService.update(
                userId, itemId, new WishlistUpdateRequest(null, 50_000, null, null, null));

        assertThat(cartCoupon(itemId).source()).isEqualTo(CouponSource.OWNED);
    }

    @Test
    @DisplayName("다른 회원이 더 나중에 본 가격으로 바뀐 상품은 바뀐 가격으로 고른다")
    void cartCoupon_priceSeenByOther_usesFollowedPrice() {
        addRateCoupon("ten", null, null, 10, null);
        addOwnedCoupon(userId, "내 쿠폰", 5_500, "2026-12-31");
        Long itemId = addItem(60_000, null);
        assertThat(cartCoupon(itemId).source()).isEqualTo(CouponSource.EVENT);

        Instant later = NOW.plus(Duration.ofHours(1));
        clock.set(later);
        addItem(createUser(null), 50_000, null, later);

        assertThat(cartCoupon(itemId).source()).isEqualTo(CouponSource.OWNED);
        assertThat(wishlistService.getItems(userId).items().getFirst().expectedPrice())
                .isEqualTo(50_000);
    }

    @Test
    @DisplayName("할인액이 같으면 행사 쿠폰이 먼저고, 보유 쿠폰끼리는 만료일이 가까운 것이 먼저다")
    void cartCoupon_sameDiscount_followsCombinationOrder() {
        addOwnedCoupon(userId, "늦게 끝나는 쿠폰", 5_000, "2026-12-31");
        addOwnedCoupon(userId, "먼저 끝나는 쿠폰", 5_000, "2026-12-25");
        Long itemId = addItem(50_000, null);
        assertThat(cartCoupon(itemId).name()).isEqualTo("먼저 끝나는 쿠폰");

        addRateCoupon("ten", null, null, 10, null);

        assertThat(cartCoupon(itemId).source()).isEqualTo(CouponSource.EVENT);
    }

    @Test
    @DisplayName("시작 전이거나 끝난 행사 쿠폰, 만료된 쿠폰, 남의 보유 쿠폰은 고르지 않아 null이다")
    void cartCoupon_noUsableCoupon_isNull() {
        addRateCoupon("before", 10, "2026-12-23T03:00:01Z", ENDS_LATER);
        addRateCoupon("ended", 10, STARTED, "2026-12-23T02:59:59Z");
        addOwnedCoupon(userId, "만료된 쿠폰", 5_000, "2026-12-22");
        addOwnedCoupon(createUser(null), "남의 쿠폰", 5_000, "2026-12-31");
        Long itemId = addItem(60_000, null);

        assertThat(cartCoupon(itemId)).isNull();
    }

    @Test
    @DisplayName("행사 쿠폰은 시작하는 시각과 끝나는 시각에도 고른다")
    void cartCoupon_atStartAndEnd_isUsable() {
        addRateCoupon("exact", 10, "2026-12-23T03:00:00Z", "2026-12-23T04:00:00Z");
        Long itemId = addItem(60_000, null);

        assertThat(cartCoupon(itemId)).isNotNull();
        clock.set(Instant.parse("2026-12-23T04:00:00Z"));
        assertThat(cartCoupon(itemId)).isNotNull();
        clock.set(Instant.parse("2026-12-23T04:00:01Z"));
        assertThat(cartCoupon(itemId)).isNull();
    }

    @Test
    @DisplayName("쿠폰이 많아져도 SQL 수는 그대로다")
    void cartCoupon_manyCoupons_usesSameStatements() {
        Long itemId = addItem(60_000, null);
        long withoutCoupons = countStatements(itemId);
        for (int i = 1; i <= 20; i++) {
            addRateCoupon("event-" + i, null, null, i, null);
            addOwnedCoupon(userId, "쿠폰 " + i, i * 100, "2026-12-31");
        }

        assertThat(countStatements(itemId)).isEqualTo(withoutCoupons);
        assertThat(cartCoupon(itemId).discountRate()).isEqualTo(20);
    }

    private AppliedCartCouponResponse cartCoupon(Long itemId) {
        return priceRecordService.getPriceRecords(userId, itemId).cartCoupon();
    }

    private Long createUser(Integer grade) {
        return jdbc.queryForObject(
                "insert into users (musinsa_grade, created_at, updated_at)"
                        + " values (?, now(), now()) returning id",
                Long.class,
                grade);
    }

    private Long addItem(int salePrice, Integer couponPrice) {
        return addItem(userId, salePrice, couponPrice, NOW);
    }

    private Long addItem(Long ownerId, int salePrice, Integer couponPrice, Instant capturedAt) {
        WishlistItemResponse added =
                wishlistService
                        .add(
                                ownerId,
                                new WishlistAddRequest(
                                        List.of(
                                                new WishlistAddItemRequest(
                                                        "브랜드",
                                                        "니트",
                                                        null,
                                                        null,
                                                        salePrice,
                                                        couponPrice,
                                                        capturedAt,
                                                        false,
                                                        false))))
                        .results()
                        .getFirst()
                        .item();
        return added.id();
    }

    private void addRateCoupon(
            String code, Integer minAmount, Integer minCount, int rate, Integer maxDiscount) {
        addCoupon(code, minAmount, minCount, rate, maxDiscount, STARTED, ENDS_LATER);
    }

    private void addRateCoupon(String code, int rate, String validFrom, String validUntil) {
        addCoupon(code, null, null, rate, null, validFrom, validUntil);
    }

    private void addCoupon(
            String code,
            Integer minAmount,
            Integer minCount,
            int rate,
            Integer maxDiscount,
            String validFrom,
            String validUntil) {
        jdbc.update(
                "insert into cart_coupons (event_id, code, min_amount, min_count, discount_rate,"
                        + " max_discount_amount, is_stackable, valid_from, valid_until, collected_at,"
                        + " created_at, updated_at)"
                        + " values (1, ?, ?, ?, ?, ?, true, ?::timestamptz, ?::timestamptz,"
                        + " ?::timestamptz, now(), now())",
                code,
                minAmount,
                minCount,
                rate,
                maxDiscount,
                validFrom,
                validUntil,
                STARTED);
    }

    private void addOwnedCoupon(Long ownerId, String name, int discountAmount, String validUntil) {
        jdbc.update(
                "insert into owned_coupons (user_id, name, discount_amount, valid_until,"
                        + " created_at, updated_at)"
                        + " values (?, ?, ?, ?::date, now(), now())",
                ownerId,
                name,
                discountAmount,
                validUntil);
    }

    private long countStatements(Long itemId) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            priceRecordService.getPriceRecords(userId, itemId);
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }
}
