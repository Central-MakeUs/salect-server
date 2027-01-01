package com.salect.combination.domain;

import static com.salect.combination.domain.Coupons.amountCoupon;
import static com.salect.combination.domain.Coupons.rateCoupon;
import static com.salect.combination.domain.Coupons.withEnd;
import static org.assertj.core.api.Assertions.assertThat;

import com.salect.pricing.domain.CartCouponOffer;
import com.salect.pricing.domain.CouponSource;
import com.salect.pricing.domain.UnitPricing;
import com.salect.wishlist.domain.ProductCategory;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 무작위 입력의 결과를 모든 조합을 하나씩 계산한 정답과 비교한다. 정답은 실제 코드의 계산을 쓰지 않고 따로 구한다. */
class CombinationPickerRandomTest {

    private static final long SEED = 20261225L;

    @Test
    @DisplayName(
            "상한이 0이나 1이어도 예산에 드는 조합이 있으면 답이 있고, 고정 상품은 모두 있으며, 분류 수는 쿠폰 없이 가장 싼 상품부터 담을 때보다 적지 않다")
    void pick_noVisitsLeft_hasAnswer() {
        Random random = new Random(SEED);
        int empty = 0;
        int withMustBuy = 0;
        for (int round = 0; round < 10_000; round++) {
            Input input =
                    Input.random(
                            random,
                            random.nextInt(11),
                            round % 2 == 0 ? 100 : 1,
                            Coupons.randomGradeDiscountBasisPoints(random));
            if (input.isMustBuyOverBudget()) {
                continue;
            }

            Optional<RecommendedCombinations> picked = input.pick(round % 4 / 2);

            String description = "round %d: %s".formatted(round, input);
            assertThat(picked.isPresent())
                    .as(description)
                    .isEqualTo(input.bruteForceCount() != null);
            if (picked.isEmpty()) {
                empty++;
                continue;
            }
            input.assertValid(picked.get().maxDiscount(), description);
            input.assertValid(picked.get().maxCount(), description);
            input.assertValid(picked.get().variety(), description);
            assertThat(Input.categoryCount(picked.get().variety().items()))
                    .as(description)
                    .isGreaterThanOrEqualTo(input.categoryCountWithoutCoupon());
            withMustBuy += input.items().stream().anyMatch(CombinationItem::isMustBuy) ? 1 : 0;
        }
        assertThat(empty).isGreaterThan(100);
        assertThat(withMustBuy).isGreaterThan(1_000);
    }

    @Test
    @DisplayName("후보가 20개 이하면 최다 구매와 최다 종류가 전체 탐색의 정답과 같다")
    void pick_fewCandidates_matchesBruteForce() {
        Random random = new Random(SEED);
        int recommended = 0;
        int couponUsed = 0;
        int itemSaved = 0;
        int usableOnlyBeforeGradeDiscount = 0;
        VarietyCounts varieties = new VarietyCounts();
        for (int round = 0; round < 20_000; round++) {
            Input input =
                    Input.random(
                            random,
                            random.nextInt(11),
                            round % 2 == 0 ? 100 : 1,
                            Coupons.randomGradeDiscountBasisPoints(random));
            if (input.isMustBuyOverBudget()) {
                continue;
            }

            Optional<RecommendedCombinations> picked = input.pick();

            Score maxCount = input.bruteForceCount();
            String description = "round %d: %s".formatted(round, input);
            assertThat(picked.isPresent()).as(description).isEqualTo(maxCount != null);
            if (picked.isEmpty()) {
                continue;
            }
            recommended++;
            couponUsed += picked.get().maxCount().price().coupon() != null ? 1 : 0;
            itemSaved += Input.itemSaved(picked.get().maxCount().items()) > 0 ? 1 : 0;
            usableOnlyBeforeGradeDiscount +=
                    Input.isCouponUsableOnlyBeforeGradeDiscount(picked.get().maxCount()) ? 1 : 0;
            assertThat(Score.of(picked.get().maxCount())).as(description).isEqualTo(maxCount);
            input.checkVariety(picked.get(), description, varieties);
            input.assertValid(picked.get().maxDiscount(), description);
        }
        // 한쪽으로 치우친 입력만 비교하고 통과하지 않게 한다
        assertThat(recommended).isGreaterThan(5_000);
        assertThat(couponUsed).isGreaterThan(2_000);
        assertThat(itemSaved).isGreaterThan(2_000);
        assertThat(usableOnlyBeforeGradeDiscount).isGreaterThan(1_000);
        assertThat(varieties.minAmountCouponUsed).isGreaterThan(1_000);
    }

    @Test
    @DisplayName("후보가 20개를 넘어도 최다 종류가 분류마다 하나씩 담는 모든 조합 중 정답과 같다")
    void variety_manyCandidates_matchesBruteForce() {
        Random random = new Random(SEED);
        VarietyCounts varieties = new VarietyCounts();
        for (int round = 0; round < 300; round++) {
            Input input =
                    Input.random(
                            random,
                            21 + random.nextInt(10),
                            round % 2 == 0 ? 100 : 1 + random.nextInt(1_000),
                            Coupons.randomGradeDiscountBasisPoints(random));
            if (input.isMustBuyOverBudget()) {
                continue;
            }
            String description = "round %d: %s".formatted(round, input);
            input.pick().ifPresent(picked -> input.checkVariety(picked, description, varieties));
        }
        assertThat(varieties.minAmountCouponUsed).isGreaterThan(30);
    }

    @Test
    @DisplayName("상품 하나만으로는 예산을 넘을 때도 최다 종류가 정답과 같고, 분류마다 하나씩으로 예산에 들지 않으면 최다 구매와 같다")
    void variety_nothingFitsAlone_matchesBruteForceOrMaxCount() {
        Random random = new Random(SEED);
        VarietyCounts varieties = new VarietyCounts();
        for (int round = 0; round < 1_000; round++) {
            Input input =
                    Input.random(
                                    random,
                                    1 + random.nextInt(10),
                                    100,
                                    Coupons.randomGradeDiscountBasisPoints(random))
                            .withNothingFittingAlone(random);
            String description = "round %d: %s".formatted(round, input);
            input.pick().ifPresent(picked -> input.checkVariety(picked, description, varieties));
        }
        assertThat(varieties.onePerCategory).isGreaterThan(100);
        assertThat(varieties.sameAsMaxCount).isGreaterThan(50);
    }

    @Test
    @DisplayName("후보가 20개를 넘어도 등급 할인이 없고 단가가 100원 단위면 최다 구매가 전체 탐색의 정답과 같다")
    void pick_manyCandidates_matchesBruteForceCount() {
        Random random = new Random(SEED);
        int recommended = 0;
        int couponUsed = 0;
        for (int round = 0; round < 200; round++) {
            Input input = Input.random(random, 21 + random.nextInt(2), 100, 0);
            if (input.isMustBuyOverBudget()) {
                continue;
            }

            Optional<RecommendedCombinations> picked = input.pick();

            Score expected = input.bruteForceCount();
            String description = "round %d: %s".formatted(round, input);
            assertThat(picked.map(result -> Score.of(result.maxCount())).orElse(null))
                    .as(description)
                    .isEqualTo(expected);
            if (picked.isPresent()) {
                recommended++;
                couponUsed += picked.get().maxCount().price().coupon() != null ? 1 : 0;
                input.assertValid(picked.get().maxDiscount(), description);
                input.assertValid(picked.get().variety(), description);
            }
        }
        assertThat(recommended).isGreaterThan(100);
        assertThat(couponUsed).isGreaterThan(50);
    }

    @Test
    @DisplayName("후보가 20개를 넘고 등급 할인이 있어도 최다 구매가 예산을 넘지 않고, 대부분 전체 탐색과 상품 수가 같다")
    void pick_manyGradeDiscountedCandidates_isCloseToBruteForceCount() {
        Random random = new Random(SEED);
        int recommended = 0;
        int sameCount = 0;
        int sameScore = 0;
        int usableOnlyBeforeGradeDiscount = 0;
        for (int round = 0; round < 200; round++) {
            Input input =
                    Input.random(
                            random,
                            21,
                            round % 2 == 0 ? 100 : 1 + random.nextInt(1_000),
                            Coupons.randomGradeDiscountBasisPoints(random));
            Score expected = input.isMustBuyOverBudget() ? null : input.bruteForceCount();
            if (expected == null) {
                continue;
            }
            recommended++;
            Combination maxCount = input.pick().map(RecommendedCombinations::maxCount).orElse(null);
            if (maxCount == null) {
                continue;
            }
            String description = "round %d: %s".formatted(round, input);
            input.assertValid(maxCount, description);
            Score score = Score.of(maxCount);
            assertThat(score.isBetterThan(expected)).as(description).isFalse();
            sameCount += score.count() == expected.count() ? 1 : 0;
            sameScore += score.equals(expected) ? 1 : 0;
            usableOnlyBeforeGradeDiscount +=
                    Input.isCouponUsableOnlyBeforeGradeDiscount(maxCount) ? 1 : 0;
        }
        assertThat(usableOnlyBeforeGradeDiscount).isGreaterThan(20);
        assertThat(sameCount).isGreaterThan(recommended * 9 / 10);
        // 상품 수가 같아도 덜 아끼는 조합으로 나빠지지 않는지 본다
        assertThat(sameScore).isGreaterThan(recommended * 8 / 10);
    }

    @Test
    @DisplayName("상품이 많고 단가가 100원 단위가 아니어도 예산을 넘지 않고, 최다 구매의 상품 수가 다른 조합보다 적지 않다")
    void pick_manyUnevenPrices_hasMostItems() {
        Random random = new Random(SEED);
        int usableOnlyBeforeGradeDiscount = 0;
        for (int round = 0; round < 300; round++) {
            Input input =
                    Input.random(
                            random,
                            21 + random.nextInt(60),
                            1 + random.nextInt(100_000),
                            Coupons.randomGradeDiscountBasisPoints(random));
            if (input.isMustBuyOverBudget()) {
                continue;
            }
            String description = "round %d: %s".formatted(round, input);
            RecommendedCombinations picked = input.pick().orElse(null);
            if (picked == null) {
                continue;
            }
            for (Combination combination :
                    List.of(picked.maxDiscount(), picked.maxCount(), picked.variety())) {
                input.assertValid(combination, description);
                assertThat(picked.maxCount().items())
                        .as(description)
                        .hasSizeGreaterThanOrEqualTo(combination.items().size());
                usableOnlyBeforeGradeDiscount +=
                        Input.isCouponUsableOnlyBeforeGradeDiscount(combination) ? 1 : 0;
            }
        }
        assertThat(usableOnlyBeforeGradeDiscount).isGreaterThan(50);
    }

    @Test
    @DisplayName("후보가 20개 이하면 쿠폰이 끝난 뒤의 수가 남은 쿠폰으로 전체 탐색한 정답과 같고, 지금 수보다 크지 않다")
    void afterCouponEnds_fewCandidates_matchesBruteForce() {
        Random random = new Random(SEED);
        AfterCounts counts = new AfterCounts();
        for (int round = 0; round < 5_000; round++) {
            // 전체 탐색은 후보가 하나 늘 때마다 두 배 느려지므로 많은 후보는 가끔만 본다
            int candidateCount = round % 100 == 0 ? 11 + random.nextInt(10) : random.nextInt(11);
            Input input =
                    Input.random(
                                    random,
                                    candidateCount,
                                    round % 2 == 0 ? 100 : 1,
                                    Coupons.randomGradeDiscountBasisPoints(random))
                            .withRandomEnds(random);

            input.checkAfterCouponEnds("round %d: %s".formatted(round, input), true, counts);
        }
        counts.assertVaried(300);
    }

    @Test
    @DisplayName("후보가 20개를 넘어 근사로 골라도 쿠폰이 끝난 뒤의 수가 지금 수보다 크지 않다")
    void afterCouponEnds_manyCandidates_isNotLargerThanNow() {
        Random random = new Random(SEED);
        AfterCounts counts = new AfterCounts();
        for (int round = 0; round < 500; round++) {
            Input input =
                    Input.random(
                                    random,
                                    21 + random.nextInt(60),
                                    1 + random.nextInt(100_000),
                                    Coupons.randomGradeDiscountBasisPoints(random))
                            .withRandomEnds(random);

            input.checkAfterCouponEnds("round %d: %s".formatted(round, input), false, counts);
        }
        counts.assertVaried(20);
    }

    /** 무작위 입력이 한쪽으로 치우치지 않았는지 보려고 센 결과. */
    private static final class AfterCounts {

        private int decreased;
        private int same;
        private int missing;

        void add(Integer after, int now) {
            if (after == null) {
                missing++;
            } else if (after < now) {
                decreased++;
            } else {
                same++;
            }
        }

        void assertVaried(int minimum) {
            assertThat(decreased).isGreaterThan(minimum);
            assertThat(same).isGreaterThan(minimum);
            assertThat(missing).isGreaterThan(minimum);
        }
    }

    /** 최다 종류에서 쿠폰의 금액 조건을 쓴 입력과, 분류마다 하나씩으로는 예산에 들지 않는 입력을 빠뜨리지 않았는지 보려고 센 결과. */
    private static final class VarietyCounts {

        private int onePerCategory;
        private int minAmountCouponUsed;
        private int sameAsMaxCount;
    }

    /** 상품 수가 많을수록, 같으면 많이 아낄수록, 그다음 결제 금액이 작을수록 좋다. */
    private record Score(int count, long saved, long payment) {

        static Score of(Combination combination) {
            return new Score(
                    combination.items().size(),
                    combination.price().savedAmount(),
                    combination.price().paymentAmount());
        }

        boolean isBetterThan(Score other) {
            if (other == null || count != other.count) {
                return other == null || count > other.count;
            }
            return saved != other.saved ? saved > other.saved : payment < other.payment;
        }
    }

    /** 분류가 많을수록, 같으면 할인율 합이 높을수록, 그다음 결제 금액이 작을수록 좋다. */
    private record VarietyScore(int categories, int rates, long payment) {

        boolean isBetterThan(VarietyScore other) {
            if (other == null || categories != other.categories) {
                return other == null || categories > other.categories;
            }
            return rates != other.rates ? rates > other.rates : payment < other.payment;
        }
    }

    private record Input(List<CombinationItem> items, List<CartCouponOffer> coupons, long budget) {

        /** 등급 할인 전 금액은 priceUnit 단위이고, 판매가는 그 금액과 같거나 더 비싸다. */
        static Input random(
                Random random, int candidateCount, int priceUnit, int gradeDiscountBasisPoints) {
            int maxPrice = random.nextBoolean() ? 5 : 300; // 같은 가격이 자주 나오게 한다
            int scale = maxPrice * priceUnit;
            boolean hasItemDiscount = random.nextInt(4) != 0;
            int mustBuyCount = random.nextInt(3);
            UnitPricing unitPricing = new UnitPricing(gradeDiscountBasisPoints);
            List<CombinationItem> items = new ArrayList<>();
            for (int i = 0; i < mustBuyCount + candidateCount; i++) {
                int price = (random.nextInt(maxPrice) + 1) * priceUnit;
                int couponSaved =
                        hasItemDiscount && random.nextInt(3) != 0 ? random.nextInt(scale) : 0;
                items.add(
                        CombinationItem.of(
                                i + 1L,
                                ProductCategory.values()[random.nextInt(8)],
                                price + couponSaved,
                                price,
                                random.nextInt(7) - 3,
                                i < mustBuyCount,
                                unitPricing));
            }
            int budget = 1 + random.nextInt(scale * 5);
            List<CartCouponOffer> coupons = new ArrayList<>();
            for (int i = random.nextInt(random.nextInt(4) == 0 ? 25 : 6); i > 0; i--) {
                Integer minAmount = random.nextInt(3) == 0 ? null : 1 + random.nextInt(budget * 2);
                Integer minCount =
                        random.nextBoolean()
                                ? null
                                : 1 + random.nextInt(random.nextInt(4) == 0 ? 25 : 6);
                coupons.add(
                        random.nextBoolean()
                                ? amountCoupon(minAmount, minCount, 1 + random.nextInt(scale * 2))
                                : rateCoupon(
                                        minAmount,
                                        minCount,
                                        1 + random.nextInt(random.nextInt(5) == 0 ? 100 : 30),
                                        random.nextBoolean()
                                                ? null
                                                : 1 + random.nextInt(scale * 2)));
            }
            CartCouponOffer tightCoupon =
                    random.nextBoolean() ? randomTightCoupon(random, items, budget) : null;
            if (tightCoupon != null) {
                coupons.add(tightCoupon);
            }
            return new Input(items, coupons, budget);
        }

        /** 상품과 할인은 그대로 두고, 쿠폰마다 출처와 끝나는 시각을 셋 중 하나로 정한다. */
        Input withRandomEnds(Random random) {
            Instant firstEnd = Instant.parse("2026-12-29T14:59:59Z");
            return new Input(
                    items,
                    coupons.stream()
                            .map(
                                    coupon ->
                                            withEnd(
                                                    coupon,
                                                    random.nextInt(4) == 0
                                                            ? CouponSource.OWNED
                                                            : CouponSource.EVENT,
                                                    firstEnd.plus(
                                                            random.nextInt(3), ChronoUnit.DAYS)))
                            .toList(),
                    budget);
        }

        /** 고정 상품이 없고, 여러 개를 담아야 쓸 수 있는 쿠폰 한 장이 있어야만 예산에 든다. */
        Input withNothingFittingAlone(Random random) {
            List<CombinationItem> unpinned =
                    items.stream()
                            .map(
                                    item ->
                                            new CombinationItem(
                                                    item.id(),
                                                    item.category(),
                                                    item.priceBeforeGradeDiscount(),
                                                    item.unitPrice(),
                                                    item.discountRate(),
                                                    false))
                            .toList();
            int cheapest =
                    unpinned.stream().mapToInt(CombinationItem::unitPrice).min().orElseThrow();
            return new Input(
                    unpinned,
                    List.of(rateCoupon(null, 2 + random.nextInt(4), 80 + random.nextInt(20), null)),
                    Math.max(0, cheapest - 1));
        }

        void checkAfterCouponEnds(String description, boolean isExact, AfterCounts counts) {
            CartDiscount discount = new CartDiscount(coupons);
            int budget = Math.toIntExact(this.budget);
            AfterCouponEnds after = new AfterCouponEnds(budget, items, discount);
            for (PickedCombination picked :
                    Recommendation.of(budget, items, discount).combinations()) {
                if (picked.kind() == CombinationKind.MAX_COUNT) {
                    check(picked, after.itemCount(picked), false, description, isExact, counts);
                }
                if (picked.kind() == CombinationKind.VARIETY) {
                    check(picked, after.categoryCount(picked), true, description, isExact, counts);
                }
            }
        }

        private void check(
                PickedCombination picked,
                Integer after,
                boolean isByCategory,
                String description,
                boolean isExact,
                AfterCounts counts) {
            CartCouponOffer applied = picked.combination().price().coupon();
            if (applied == null || applied.source() == CouponSource.OWNED) {
                assertThat(after).as(description).isNull();
                return;
            }
            List<CombinationItem> chosen = picked.combination().items();
            int now = isByCategory ? categoryCount(chosen) : chosen.size();
            if (isExact) {
                Input remaining = endingAfter(applied.validUntil());
                List<CombinationItem> variety =
                        isByCategory ? remaining.varietyAfterMustBuys() : null;
                if (variety != null) {
                    assertThat(after).as(description).isEqualTo(categoryCount(variety));
                } else {
                    Score count = remaining.countAfterMustBuys();
                    assertThat(after == null).as(description).isEqualTo(count == null);
                    if (!isByCategory && count != null) {
                        assertThat(after).as(description).isEqualTo(count.count());
                    }
                }
            }
            if (after != null) {
                assertThat(after).as(description).isBetween(1, now);
            }
            counts.add(after, now);
        }

        private Input endingAfter(Instant end) {
            return new Input(
                    items,
                    coupons.stream().filter(coupon -> coupon.validUntil().isAfter(end)).toList(),
                    budget);
        }

        // 상품을 더 담으면 쿠폰을 쓸 수 있어 예산에 들더라도, 추천할 때처럼 고정 상품만의 금액을 먼저 본다
        private Score countAfterMustBuys() {
            return isMustBuyOverBudget() ? null : bruteForceCount();
        }

        private List<CombinationItem> varietyAfterMustBuys() {
            return isMustBuyOverBudget() ? null : bruteForceVariety();
        }

        /** 예산을 넘는 어떤 조합이 등급 할인 전 합계로 조건을 꼭 채우고, 할인하면 예산과 같아지는 쿠폰. 그런 조합을 못 만들면 null이다. */
        private static CartCouponOffer randomTightCoupon(
                Random random, List<CombinationItem> items, int budget) {
            List<CombinationItem> shuffled = new ArrayList<>(items);
            Collections.shuffle(shuffled, random);
            long target = budget + 1L + random.nextInt(budget);
            for (int count = 1; count <= shuffled.size(); count++) {
                List<CombinationItem> chosen = shuffled.subList(0, count);
                if (total(chosen) >= target) {
                    return amountCoupon(
                            Math.toIntExact(totalBeforeGradeDiscount(chosen)),
                            null,
                            Math.toIntExact(total(chosen) - budget));
                }
            }
            return null;
        }

        Optional<RecommendedCombinations> pick(long maxVisits) {
            return new CombinationPicker(new CartDiscount(coupons), maxVisits).pick(items, budget);
        }

        /** 고정 상품이 없는 분류의 가장 싼 상품을 싼 것부터, 쿠폰 없이 예산에 들 때까지 담을 때의 분류 수. */
        int categoryCountWithoutCoupon() {
            List<CombinationItem> chosen =
                    new ArrayList<>(items.stream().filter(CombinationItem::isMustBuy).toList());
            for (CombinationItem item :
                    items.stream()
                            .sorted(Comparator.comparingInt(CombinationItem::unitPrice))
                            .toList()) {
                boolean isNew =
                        chosen.stream().noneMatch(other -> other.category() == item.category());
                if (isNew && total(chosen) + item.unitPrice() <= budget) {
                    chosen.add(item);
                }
            }
            return categoryCount(chosen);
        }

        Optional<RecommendedCombinations> pick() {
            return new CombinationPicker(new CartDiscount(coupons)).pick(items, budget);
        }

        boolean isMustBuyOverBudget() {
            List<CombinationItem> mustBuys =
                    items.stream().filter(CombinationItem::isMustBuy).toList();
            return total(mustBuys) - couponDiscount(mustBuys) > budget;
        }

        /** 고정 상품을 넣은 모든 조합 중 가장 좋은 점수. 예산에 드는 조합이 없으면 null이다. */
        Score bruteForceCount() {
            return bestCountFrom(0, 0, 0, 0, null);
        }

        private Score bestCountFrom(
                int index, long totalBeforeGradeDiscount, long total, int count, Score best) {
            if (index == items.size()) {
                // 조합이 수백만 개라, 이미 진 조합은 쿠폰을 비교하지 않는다
                if (count == 0 || best != null && count < best.count()) {
                    return best;
                }
                long discount = couponDiscount(totalBeforeGradeDiscount, total, count);
                Score score =
                        new Score(
                                count,
                                totalBeforeGradeDiscount - total + discount,
                                total - discount);
                return score.payment() <= budget && score.isBetterThan(best) ? score : best;
            }
            CombinationItem item = items.get(index);
            Score withItem =
                    bestCountFrom(
                            index + 1,
                            totalBeforeGradeDiscount + item.priceBeforeGradeDiscount(),
                            total + item.unitPrice(),
                            count + 1,
                            best);
            return item.isMustBuy()
                    ? withItem
                    : bestCountFrom(index + 1, totalBeforeGradeDiscount, total, count, withItem);
        }

        /** 분류마다 하나씩으로 예산에 드는 조합이 있으면 정답과 상품까지 같고, 없으면 최다 구매와 같은지 본다. */
        void checkVariety(
                RecommendedCombinations picked, String description, VarietyCounts counts) {
            List<CombinationItem> expected = bruteForceVariety();
            if (expected == null) {
                assertThat(picked.variety()).as(description).isEqualTo(picked.maxCount());
                counts.sameAsMaxCount++;
                return;
            }
            assertValid(picked.variety(), description);
            assertThat(picked.variety().items()).as(description).isEqualTo(expected);
            CartCouponOffer coupon = picked.variety().price().coupon();
            counts.onePerCategory++;
            counts.minAmountCouponUsed += coupon != null && coupon.minAmount() != null ? 1 : 0;
        }

        /**
         * 고정 상품을 모두 넣고 나머지 분류에서 많아야 하나씩 담는 모든 조합 중 가장 좋은 것. 똑같이 좋으면 목록에서 앞에 있는 상품을 담은 조합이다. 예산에 드는
         * 조합이 없으면 null이다.
         */
        private List<CombinationItem> bruteForceVariety() {
            BestVariety best = new BestVariety();
            visitVariety(0, new ArrayList<>(), 0, best);
            return best.items;
        }

        // 담는 쪽을 먼저 보므로 똑같이 좋은 조합 중 앞에 있는 상품을 담은 조합이 먼저 나온다
        private void visitVariety(
                int index, List<CombinationItem> chosen, int categories, BestVariety best) {
            if (index == items.size()) {
                long payment = total(chosen) - couponDiscount(chosen);
                VarietyScore score =
                        new VarietyScore(
                                Integer.bitCount(categories),
                                chosen.stream().mapToInt(CombinationItem::discountRate).sum(),
                                payment);
                if (!chosen.isEmpty() && payment <= budget && score.isBetterThan(best.score)) {
                    best.score = score;
                    best.items = List.copyOf(chosen);
                }
                return;
            }
            CombinationItem item = items.get(index);
            int category = 1 << item.category().ordinal();
            if (item.isMustBuy() || (categories & category) == 0) {
                chosen.add(item);
                visitVariety(index + 1, chosen, categories | category, best);
                chosen.removeLast();
            }
            if (!item.isMustBuy()) {
                visitVariety(index + 1, chosen, categories, best);
            }
        }

        private static final class BestVariety {

            private VarietyScore score;
            private List<CombinationItem> items;
        }

        void assertValid(Combination combination, String description) {
            List<CombinationItem> chosen = combination.items();
            long discount = couponDiscount(chosen);
            assertThat(chosen).as(description).isNotEmpty().doesNotHaveDuplicates();
            assertThat(items).as(description).containsSubsequence(chosen);
            assertThat(chosen)
                    .as(description)
                    .containsAll(items.stream().filter(CombinationItem::isMustBuy).toList());
            assertThat(combination.price().savedAmount())
                    .as(description)
                    .isEqualTo(itemSaved(chosen) + discount);
            assertThat(combination.price().paymentAmount())
                    .as(description)
                    .isEqualTo(total(chosen) - discount)
                    .isLessThanOrEqualTo(budget);
        }

        private long couponDiscount(List<CombinationItem> chosen) {
            return couponDiscount(totalBeforeGradeDiscount(chosen), total(chosen), chosen.size());
        }

        private long couponDiscount(long totalBeforeGradeDiscount, long total, int count) {
            long best = 0;
            for (CartCouponOffer coupon : coupons) {
                boolean isShort =
                        coupon.minAmount() != null && totalBeforeGradeDiscount < coupon.minAmount()
                                || coupon.minCount() != null && count < coupon.minCount();
                if (isShort) {
                    continue;
                }
                long discount =
                        coupon.discountAmount() != null
                                ? coupon.discountAmount()
                                : total * coupon.discountRate() / 100;
                if (coupon.maxDiscountAmount() != null) {
                    discount = Math.min(discount, coupon.maxDiscountAmount());
                }
                best = Math.max(best, Math.min(discount, total));
            }
            return best;
        }

        static boolean isCouponUsableOnlyBeforeGradeDiscount(Combination combination) {
            return Coupons.isUsableOnlyBeforeGradeDiscount(
                    combination.price().coupon(), total(combination.items()));
        }

        private static long totalBeforeGradeDiscount(List<CombinationItem> chosen) {
            return chosen.stream().mapToLong(CombinationItem::priceBeforeGradeDiscount).sum();
        }

        private static long total(List<CombinationItem> chosen) {
            return chosen.stream().mapToLong(CombinationItem::unitPrice).sum();
        }

        static long itemSaved(List<CombinationItem> chosen) {
            return totalBeforeGradeDiscount(chosen) - total(chosen);
        }

        static int categoryCount(List<CombinationItem> chosen) {
            return (int) chosen.stream().map(CombinationItem::category).distinct().count();
        }
    }
}
