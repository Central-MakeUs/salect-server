package com.salect.combination.domain;

import static com.salect.combination.domain.Coupons.amountCoupon;
import static com.salect.combination.domain.Coupons.rateCoupon;
import static org.assertj.core.api.Assertions.assertThat;

import com.salect.pricing.domain.UnitPricing;
import com.salect.wishlist.domain.ProductCategory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 조합 고르는 규칙을 손으로 계산한 값으로 확인한다. 상품은 위시리스트처럼 고정 상품 먼저, 그다음 최근에 담은 순으로 넣는다. */
class CombinationPickerTest {

    private final List<CombinationItem> items = new ArrayList<>();
    private final List<CartCouponOffer> coupons = new ArrayList<>();

    @Test
    @DisplayName("최대 할인은 할인율이 높은 순으로 담고, 예산을 넘는 상품은 건너뛰고 다음을 본다")
    void maxDiscount_overBudgetItem_isSkipped() {
        long low = add(ProductCategory.TOP, 10_000, -5);
        long high = add(ProductCategory.TOP, 60_000, 30);
        add(ProductCategory.TOP, 50_000, 20);
        long middle = add(ProductCategory.TOP, 30_000, 10);

        assertThat(ids(pick(100_000).maxDiscount())).containsExactly(low, high, middle);
    }

    @Test
    @DisplayName("할인율이 같으면 싼 상품을, 가격도 같으면 최근에 담은 상품을 먼저 담는다")
    void maxDiscount_sameRate_prefersCheaperThenRecent() {
        add(ProductCategory.TOP, 20_000, 10);
        long recent = add(ProductCategory.TOP, 10_000, 10);
        add(ProductCategory.TOP, 10_000, 10);

        assertThat(ids(pick(10_000).maxDiscount())).containsExactly(recent);
    }

    @Test
    @DisplayName("할인율이 같으면 단가가 비싸도 등급 할인으로 많이 아낀 상품을 먼저 담는다")
    void maxDiscount_sameRate_prefersItemSaved() {
        addGradeDiscounted(ProductCategory.TOP, 10_000, 9_000, 10);
        long saved = addGradeDiscounted(ProductCategory.TOP, 20_000, 15_000, 10);
        addGradeDiscounted(ProductCategory.TOP, 16_000, 11_001, 10);

        assertThat(ids(pick(15_000).maxDiscount())).containsExactly(saved);
    }

    @Test
    @DisplayName("할인율이 같을 때 상품 쿠폰으로 많이 깎인 상품을 먼저 담지 않는다")
    void maxDiscount_sameRate_ignoresProductCoupon() {
        addDiscounted(ProductCategory.TOP, 20_000, 15_000, 10);
        long cheaper = addDiscounted(ProductCategory.TOP, 9_500, 9_000, 10);

        assertThat(ids(pick(15_000).maxDiscount())).containsExactly(cheaper);
    }

    @Test
    @DisplayName("등급 할인으로 아낀 금액이 같으면 단가가 싼 상품을 먼저 담는다")
    void maxDiscount_sameItemSaved_prefersCheaper() {
        addGradeDiscounted(ProductCategory.TOP, 20_000, 15_000, 10);
        long cheaper = addGradeDiscounted(ProductCategory.TOP, 17_000, 12_000, 10);

        assertThat(ids(pick(15_000).maxDiscount())).containsExactly(cheaper);
    }

    @Test
    @DisplayName("예산은 판매가가 아니라 단가와 주문 쿠폰으로 계산하고, 아낀 금액에 상품 쿠폰은 넣지 않는다")
    void pick_usesUnitPriceForBudgetAndSaved() {
        addDiscounted(ProductCategory.TOP, 60_000, 50_000, 0);
        addDiscounted(ProductCategory.SHOES, 45_000, 40_000, 0);
        CartCouponOffer coupon = amountCoupon(90_000, null, 5_000);
        coupons.add(coupon);

        RecommendedCombinations picked = pick(85_000);

        assertThat(picked.maxCount().price()).isEqualTo(new CartPrice(85_000, 5_000, coupon));
        assertThat(picked.isAllSame()).isTrue();
        assertThat(pick(84_999).maxCount().items()).hasSize(1);
    }

    @Test
    @DisplayName("등급 할인 전 합계로 쿠폰 조건을 채우면, 단가 합계가 조건보다 작아도 세 조합 모두 그 쿠폰으로 예산에 맞춘다")
    void pick_couponMinimumMetBeforeGradeDiscount_usesCoupon() {
        long mustBuy = addGradeDiscounted(ProductCategory.TOP, 20_000, 19_600, true);
        long other = addGradeDiscounted(ProductCategory.SHOES, 30_500, 29_890, false);
        coupons.add(amountCoupon(50_000, null, 5_000));

        RecommendedCombinations picked = pick(44_490);

        assertThat(ids(picked.maxDiscount())).containsExactly(mustBuy, other);
        assertThat(picked.isAllSame()).isTrue();
        assertThat(ids(pick(44_489).maxDiscount())).containsExactly(mustBuy);
    }

    @Test
    @DisplayName("후보가 20개를 넘어도 등급 할인 전 합계로 쿠폰 조건을 보고 예산에 맞춘다")
    void maxCount_manyCandidates_usesTotalBeforeGradeDiscount() {
        for (int i = 0; i < 25; i++) {
            addGradeDiscounted(ProductCategory.TOP, 50_500, 49_490, false);
        }
        coupons.add(amountCoupon(101_000, null, 5_000));

        assertThat(pick(93_980).maxCount().price().paymentAmount()).isEqualTo(93_980);
        assertThat(pick(93_979).maxCount().items()).hasSize(1);
    }

    @Test
    @DisplayName("상품 수가 같으면 결제 금액이 더 커도 등급 할인까지 합쳐 많이 아낀 쪽이다")
    void maxCount_sameCount_countsItemSaved() {
        add(ProductCategory.TOP, 10_000, 0);
        long saved = addGradeDiscounted(ProductCategory.TOP, 30_000, 20_000, 0);

        assertThat(ids(pick(20_000).maxCount())).containsExactly(saved);
        assertThat(ids(pick(20_000).variety())).containsExactly(saved);
    }

    @Test
    @DisplayName("상품 수가 같을 때 상품 쿠폰 할인액이 커도 등급 할인액이 큰 쪽을 고른다")
    void maxCount_sameCount_ignoresProductCoupon() {
        UnitPricing unitPricing = new UnitPricing(200);
        // 상품 쿠폰으로 40,000원, 등급 할인으로 200원 싸다
        items.add(
                CombinationItem.of(
                        1L, ProductCategory.TOP, 50_000, 10_000, null, false, unitPricing));
        // 등급 할인으로 600원 싸다
        items.add(
                CombinationItem.of(
                        2L, ProductCategory.TOP, 30_000, null, null, false, unitPricing));

        assertThat(ids(pick(29_400).maxCount())).containsExactly(2L);
        assertThat(ids(pick(29_400).variety())).containsExactly(2L);
    }

    @Test
    @DisplayName("후보가 20개를 넘어도 상품 수가 같으면 등급 할인까지 합쳐 많이 아낀 쪽이다")
    void maxCount_manyCandidates_countsItemSaved() {
        for (int i = 0; i < 25; i++) {
            add(ProductCategory.TOP, 10_000, 0);
        }
        long first = addGradeDiscounted(ProductCategory.TOP, 15_000, 10_000, 0);
        long second = addGradeDiscounted(ProductCategory.TOP, 18_000, 11_000, 0);

        assertThat(ids(pick(21_000).maxCount())).containsExactly(first, second);
    }

    @Test
    @DisplayName("후보가 20개를 넘어도 상품 쿠폰 할인액은 순서에 영향을 주지 않아, 상품 수가 같으면 결제 금액이 작은 쪽이다")
    void maxCount_manyCandidates_ignoresProductCoupon() {
        for (int i = 0; i < 25; i++) {
            add(ProductCategory.TOP, 10_000, 0);
        }
        addDiscounted(ProductCategory.TOP, 15_000, 10_000, 0);
        addDiscounted(ProductCategory.TOP, 18_000, 11_000, 0);

        assertThat(pick(21_000).maxCount().price()).isEqualTo(new CartPrice(20_000, 0, null));
    }

    @Test
    @DisplayName("후보가 20개를 넘고 단가가 100원 단위가 아니어도, 단가가 같은 상품끼리는 등급 할인으로 많이 아낀 상품을 담는다")
    void maxCount_manyUnevenCandidates_prefersSavedAmongSamePrice() {
        for (int i = 0; i < 25; i++) {
            add(ProductCategory.TOP, 9_851, 0);
        }
        long saved = addGradeDiscounted(ProductCategory.TOP, 12_000, 9_851, 0);

        assertThat(ids(pick(9_851).maxCount())).containsExactly(saved);
    }

    @Test
    @DisplayName("후보가 20개를 넘으면 최다 종류는 분류마다 판매가가 아니라 단가가 가장 싼 상품을 남긴다")
    void variety_manyCandidates_keepsCheapestUnitPrice() {
        for (int i = 0; i < 20; i++) {
            add(ProductCategory.TOP, 10_000, 50);
        }
        add(ProductCategory.SHOES, 9_000, 0);
        long cheapest = addDiscounted(ProductCategory.SHOES, 12_000, 8_000, 0);

        assertThat(ids(pick(18_000).variety())).hasSize(2).contains(cheapest);
    }

    @Test
    @DisplayName("하나씩은 넘어도 함께 사면 쿠폰으로 예산에 들 때, 최대 할인도 최다 구매와 같은 조합을 준다")
    void maxDiscount_nothingFitsAlone_usesMaxCount() {
        long first = add(ProductCategory.TOP, 30_000, 0);
        long second = add(ProductCategory.TOP, 30_000, 0);
        coupons.add(amountCoupon(60_000, 2, 40_000));

        RecommendedCombinations picked = pick(20_000);

        assertThat(ids(picked.maxCount())).containsExactly(first, second);
        assertThat(picked.maxDiscount()).isEqualTo(picked.maxCount());
        assertThat(picked.isAllSame()).isTrue();
    }

    @Test
    @DisplayName("최다 구매는 상품 수가 같으면 많이 아낀 쪽, 그다음 결제 금액이 작은 쪽이다")
    void maxCount_sameCount_prefersSavedThenCheaper() {
        add(ProductCategory.TOP, 10_000, 0);
        add(ProductCategory.TOP, 20_000, 0);
        add(ProductCategory.TOP, 40_000, 0);
        add(ProductCategory.TOP, 45_000, 0);
        assertThat(pick(60_000).maxCount().price()).isEqualTo(new CartPrice(30_000, 0, null));

        CartCouponOffer coupon = amountCoupon(50_000, null, 5_000);
        coupons.add(coupon);

        assertThat(pick(60_000).maxCount().price()).isEqualTo(new CartPrice(45_000, 5_000, coupon));
    }

    @Test
    @DisplayName("최다 종류는 상품 수보다 분류 수를 먼저 보고, 기타도 한 분류로 센다")
    void variety_prefersMoreCategories() {
        add(ProductCategory.TOP, 5_000, 0);
        long top = add(ProductCategory.TOP, 4_000, 0);
        add(ProductCategory.TOP, 5_000, 0);
        long etc = add(ProductCategory.ETC, 10_000, 0);

        RecommendedCombinations picked = pick(14_000);

        assertThat(ids(picked.variety())).containsExactly(top, etc);
        assertThat(picked.maxCount().items()).hasSize(3);
    }

    @Test
    @DisplayName("고정 상품은 할인율이 낮아도 세 조합에 모두 들어가고 목록 순서는 그대로다")
    void mustBuy_isAlwaysIncluded() {
        long mustBuy = addMustBuy(ProductCategory.TOP, 50_000, -80);
        add(ProductCategory.TOP, 60_000, 90);
        long small = add(ProductCategory.SHOES, 10_000, 0);

        RecommendedCombinations picked = pick(60_000);

        assertThat(ids(picked.maxDiscount())).containsExactly(mustBuy, small);
        assertThat(picked.isAllSame()).isTrue();
    }

    @Test
    @DisplayName("고정 상품 말고는 담을 수 없으면 고정 상품만으로 된 조합을 준다")
    void mustBuy_nothingElseFits_isPickedAlone() {
        long mustBuy = addMustBuy(ProductCategory.TOP, 50_000, 0);
        add(ProductCategory.TOP, 10_000, 0);

        assertThat(ids(pick(50_000).variety())).containsExactly(mustBuy);
    }

    @Test
    @DisplayName("예산 안에 드는 조합이 하나도 없으면 비어 있다")
    void pick_nothingFits_isEmpty() {
        add(ProductCategory.TOP, 10_000, 0);

        assertThat(new CombinationPicker(new CartDiscount(coupons)).pick(items, 9_999)).isEmpty();
        assertThat(pick(10_000).maxCount().items()).hasSize(1);
    }

    @Test
    @DisplayName("상한 없는 100% 쿠폰이면 예산과 관계없이 모두 담는다")
    void pick_freeCoupon_takesEverything() {
        add(ProductCategory.TOP, 100_000_000, 0);
        add(ProductCategory.SHOES, 100_000_000, 0);
        coupons.add(rateCoupon(null, null, 100, null));

        assertThat(pick(1).maxCount().price().savedAmount()).isEqualTo(200_000_000);
    }

    @Test
    @DisplayName("후보가 20개를 넘어도 다 담아 예산 안이면 모두 담는다")
    void maxCount_manyCandidatesAllFit_takesEverything() {
        for (int i = 1; i <= 500; i++) {
            add(ProductCategory.TOP, 10_000 + i, 0);
        }

        assertThat(pick(5_125_250).maxCount().items()).hasSize(500);
        assertThat(pick(5_125_249).maxCount().items()).hasSize(499);
    }

    @Test
    @DisplayName("후보가 20개를 넘어도 쿠폰의 금액 조건을 채우려고 비싼 상품을 고를 수 있다")
    void maxCount_manyCandidates_reachesCouponCondition() {
        for (int i = 0; i < 21; i++) {
            add(ProductCategory.TOP, 60_000, 0);
        }
        long first = add(ProductCategory.TOP, 90_000, 0);
        long second = add(ProductCategory.TOP, 80_000, 0);
        coupons.add(amountCoupon(170_000, null, 130_000));

        Combination picked = pick(40_000).maxCount();

        assertThat(ids(picked)).containsExactly(first, second);
        assertThat(picked.price().paymentAmount()).isEqualTo(40_000);
    }

    @Test
    @DisplayName("후보가 20개를 넘으면 분류마다 가장 싼 상품과 할인율이 높은 상품 20개 안에서 종류를 고른다")
    void variety_manyCandidates_keepsCheapestOfEachCategory() {
        List<Long> expected = new ArrayList<>();
        add(ProductCategory.SHOES, 3_000, -10);
        expected.add(add(ProductCategory.SHOES, 2_000, -90));
        expected.add(add(ProductCategory.TOP, 1_000, -90));
        for (int i = 0; i < 18; i++) {
            expected.add(add(ProductCategory.TOP, 10_000, 50 - i));
        }
        add(ProductCategory.TOP, 10_000, 32);
        add(ProductCategory.TOP, 9_000, 0);
        // 20개를 모두 담아야만 쓸 수 있어, 남긴 후보 20개가 그대로 결과가 된다
        coupons.add(amountCoupon(null, 20, 100_000));

        assertThat(ids(pick(1_000_000).variety())).containsExactlyElementsOf(expected);
    }

    @Test
    @DisplayName("후보를 20개로 줄여 빠진 상품을 최대 할인이 담아 분류가 더 많으면, 최다 종류도 그 조합을 준다")
    void variety_maxDiscountHasMoreCategories_usesIt() {
        for (int i = 0; i < 20; i++) {
            add(ProductCategory.TOP, 60_000, 10);
        }
        long shoes = add(ProductCategory.SHOES, 15_000, 10);
        long top = add(ProductCategory.TOP, 85_000, 0);
        coupons.add(amountCoupon(100_000, null, 30_000));

        assertThat(ids(pick(70_000).variety())).containsExactly(shoes, top);
    }

    @Test
    @DisplayName("후보를 20개로 줄여 최다 구매의 분류가 더 많으면, 최다 종류도 그만큼 많은 분류를 준다")
    void variety_maxCountHasMoreCategories_usesIt() {
        for (int i = 0; i < 20; i++) {
            add(ProductCategory.ACCESSORY, 1_000, 0);
        }
        add(ProductCategory.TOP, 30_000, 0);
        add(ProductCategory.TOP, 30_000, 0);
        add(ProductCategory.BAG, 40_000, 0);
        coupons.add(amountCoupon(100_000, null, 70_000));

        assertThat(pick(55_000).variety().items())
                .extracting(CombinationItem::category)
                .contains(ProductCategory.ACCESSORY, ProductCategory.TOP, ProductCategory.BAG);
    }

    @Test
    @DisplayName("20개를 넘게 담아야만 예산에 들면 세 조합 모두 최다 구매와 같다")
    void pick_onlyManyItemsFit_usesMaxCountForAll() {
        for (int i = 0; i < 25; i++) {
            add(ProductCategory.TOP, 10_000, 0);
        }
        coupons.add(rateCoupon(null, 21, 100, null));

        RecommendedCombinations picked = pick(5_000);

        assertThat(picked.maxCount().items()).hasSize(25);
        assertThat(picked.isAllSame()).isTrue();
    }

    @Test
    @DisplayName("가격과 예산이 커서 금액 단위를 키워도 싼 것부터 담은 개수보다 적지 않다")
    void maxCount_hugePrices_isNotWorseThanCheapestFirst() {
        for (int i = 0; i < 499; i++) {
            add(ProductCategory.TOP, 1_999_999, 0);
        }
        add(ProductCategory.TOP, 100_000_000, 0);

        assertThat(pick(99_999_950).maxCount().items()).hasSize(50);
        assertThat(pick(99_999_949).maxCount().items()).hasSize(49);
    }

    private RecommendedCombinations pick(long budget) {
        return new CombinationPicker(new CartDiscount(coupons)).pick(items, budget).orElseThrow();
    }

    private long add(ProductCategory category, int salePrice, int discountRate) {
        return add(category, salePrice, discountRate, false);
    }

    private long addMustBuy(ProductCategory category, int salePrice, int discountRate) {
        return add(category, salePrice, discountRate, true);
    }

    private long add(ProductCategory category, int salePrice, int discountRate, boolean isMustBuy) {
        return add(category, salePrice, salePrice, discountRate, isMustBuy);
    }

    /** 상품 쿠폰으로 단가가 판매가보다 싼 상품. */
    private long addDiscounted(
            ProductCategory category, int salePrice, int couponPrice, int discountRate) {
        long id = items.size() + 1L;
        items.add(
                CombinationItem.of(
                        id,
                        category,
                        salePrice,
                        couponPrice,
                        discountRate,
                        false,
                        new UnitPricing(0)));
        return id;
    }

    private long addGradeDiscounted(
            ProductCategory category, int salePrice, int unitPrice, int discountRate) {
        return add(category, salePrice, unitPrice, discountRate, false);
    }

    /** 상품 쿠폰은 없고 등급 할인으로 단가가 판매가보다 싼 상품. */
    private long addGradeDiscounted(
            ProductCategory category, int salePrice, int unitPrice, boolean isMustBuy) {
        return add(category, salePrice, unitPrice, 0, isMustBuy);
    }

    private long add(
            ProductCategory category,
            int priceBeforeGradeDiscount,
            int unitPrice,
            int discountRate,
            boolean isMustBuy) {
        long id = items.size() + 1L;
        items.add(
                new CombinationItem(
                        id,
                        category,
                        priceBeforeGradeDiscount,
                        unitPrice,
                        discountRate,
                        isMustBuy));
        return id;
    }

    private static List<Long> ids(Combination combination) {
        return combination.items().stream().map(CombinationItem::id).toList();
    }
}
