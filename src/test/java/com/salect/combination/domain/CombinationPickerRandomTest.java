package com.salect.combination.domain;

import static com.salect.combination.domain.Coupons.amountCoupon;
import static com.salect.combination.domain.Coupons.rateCoupon;
import static org.assertj.core.api.Assertions.assertThat;

import com.salect.wishlist.domain.ProductCategory;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 무작위 입력의 결과를 모든 조합을 하나씩 계산한 정답과 비교한다. 정답은 실제 코드의 계산을 쓰지 않고 따로 구한다. */
class CombinationPickerRandomTest {

    private static final long SEED = 20261225L;

    @Test
    @DisplayName("후보가 20개 이하면 최다 구매와 종류 고르게가 전체 탐색의 정답과 같다")
    void pick_fewCandidates_matchesBruteForce() {
        Random random = new Random(SEED);
        int recommended = 0;
        int couponUsed = 0;
        for (int round = 0; round < 20_000; round++) {
            Input input = Input.random(random, random.nextInt(11), round % 2 == 0 ? 100 : 1);
            if (input.isMustBuyOverBudget()) {
                continue;
            }

            Optional<RecommendedCombinations> picked = input.pick();

            Score maxCount = input.bruteForce(Input::count);
            String description = "round %d: %s".formatted(round, input);
            assertThat(picked.isPresent()).as(description).isEqualTo(maxCount != null);
            if (picked.isEmpty()) {
                continue;
            }
            recommended++;
            couponUsed += maxCount.saved() > 0 ? 1 : 0;
            assertThat(Score.of(picked.get().maxCount(), Input::count))
                    .as(description)
                    .isEqualTo(maxCount);
            assertThat(Score.of(picked.get().variety(), Input::categoryCount))
                    .as(description)
                    .isEqualTo(input.bruteForce(Input::categoryCount));
            input.assertValid(picked.get().maxDiscount(), description);
        }
        // 한쪽으로 치우친 입력만 비교하고 통과하지 않게 한다
        assertThat(recommended).isGreaterThan(5_000);
        assertThat(couponUsed).isGreaterThan(2_000);
    }

    @Test
    @DisplayName("후보가 20개를 넘어도 100원 단위 가격이면 최다 구매가 전체 탐색의 정답과 같다")
    void pick_manyCandidates_matchesBruteForceCount() {
        Random random = new Random(SEED);
        int recommended = 0;
        int couponUsed = 0;
        for (int round = 0; round < 200; round++) {
            Input input = Input.random(random, 21 + random.nextInt(2), 100);
            if (input.isMustBuyOverBudget()) {
                continue;
            }

            Optional<RecommendedCombinations> picked = input.pick();

            Score expected = input.bruteForceCount();
            String description = "round %d: %s".formatted(round, input);
            assertThat(picked.map(result -> Score.of(result.maxCount(), Input::count)).orElse(null))
                    .as(description)
                    .isEqualTo(expected);
            if (picked.isPresent()) {
                recommended++;
                couponUsed += expected.saved() > 0 ? 1 : 0;
                input.assertValid(picked.get().maxDiscount(), description);
                input.assertValid(picked.get().variety(), description);
            }
        }
        assertThat(recommended).isGreaterThan(100);
        assertThat(couponUsed).isGreaterThan(50);
    }

    @Test
    @DisplayName("상품이 많고 가격이 100원 단위가 아니어도 예산을 넘지 않고, 최다 구매의 상품 수와 종류 고르게의 분류 수가 다른 조합보다 적지 않다")
    void pick_manyUnevenPrices_isBestForEachKind() {
        Random random = new Random(SEED);
        for (int round = 0; round < 300; round++) {
            Input input =
                    Input.random(random, 21 + random.nextInt(60), 1 + random.nextInt(100_000));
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
                assertThat(Input.categoryCount(picked.variety().items()))
                        .as(description)
                        .isGreaterThanOrEqualTo(Input.categoryCount(combination.items()));
            }
        }
    }

    /** primary가 클수록, 같으면 많이 아낄수록, 그다음 결제 금액이 작을수록 좋다. */
    private record Score(int primary, long saved, long payment) {

        static Score of(Combination combination, ToIntFunction<List<CombinationItem>> primary) {
            return new Score(
                    primary.applyAsInt(combination.items()),
                    combination.price().savedAmount(),
                    combination.price().paymentAmount());
        }

        boolean isBetterThan(Score other) {
            if (other == null || primary != other.primary) {
                return other == null || primary > other.primary;
            }
            return saved != other.saved ? saved > other.saved : payment < other.payment;
        }
    }

    private record Input(List<CombinationItem> items, List<CartCouponOffer> coupons, long budget) {

        static Input random(Random random, int candidateCount, int priceUnit) {
            int maxPrice = random.nextBoolean() ? 5 : 300; // 같은 가격이 자주 나오게 한다
            int mustBuyCount = random.nextInt(3);
            List<CombinationItem> items = new ArrayList<>();
            for (int i = 0; i < mustBuyCount + candidateCount; i++) {
                items.add(
                        new CombinationItem(
                                i + 1L,
                                ProductCategory.values()[random.nextInt(8)],
                                (random.nextInt(maxPrice) + 1) * priceUnit,
                                random.nextInt(7) - 3,
                                i < mustBuyCount));
            }
            int scale = maxPrice * priceUnit;
            int budget = 1 + random.nextInt(scale * 5);
            List<CartCouponOffer> coupons = new ArrayList<>();
            for (int i = random.nextInt(6); i > 0; i--) {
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
            return new Input(items, coupons, budget);
        }

        Optional<RecommendedCombinations> pick() {
            return new CombinationPicker(new CartDiscount(coupons)).pick(items, budget);
        }

        boolean isMustBuyOverBudget() {
            List<CombinationItem> mustBuys =
                    items.stream().filter(CombinationItem::isMustBuy).toList();
            return total(mustBuys) - saved(mustBuys) > budget;
        }

        Score bruteForce(ToIntFunction<List<CombinationItem>> primary) {
            Score best = null;
            for (int mask = 1; mask < 1 << items.size(); mask++) {
                List<CombinationItem> chosen = new ArrayList<>();
                boolean hasAllMustBuys = true;
                for (int i = 0; i < items.size(); i++) {
                    if ((mask >> i & 1) == 1) {
                        chosen.add(items.get(i));
                    } else if (items.get(i).isMustBuy()) {
                        hasAllMustBuys = false;
                    }
                }
                long saved = saved(chosen);
                Score score = new Score(primary.applyAsInt(chosen), saved, total(chosen) - saved);
                if (hasAllMustBuys && score.payment() <= budget && score.isBetterThan(best)) {
                    best = score;
                }
            }
            return best;
        }

        /** {@link #bruteForce}의 상품 수 정답과 같고, 조합이 수백만 개라 합계를 이어서 구한다. */
        Score bruteForceCount() {
            List<CombinationItem> mustBuys =
                    items.stream().filter(CombinationItem::isMustBuy).toList();
            List<CombinationItem> candidates =
                    items.stream().filter(item -> !item.isMustBuy()).toList();
            long[] totals = new long[1 << candidates.size()];
            totals[0] = total(mustBuys);
            Score best = null;
            for (int mask = 0; mask < totals.length; mask++) {
                if (mask > 0) {
                    int lowest = Integer.numberOfTrailingZeros(mask);
                    totals[mask] = totals[mask & (mask - 1)] + candidates.get(lowest).salePrice();
                }
                int count = mustBuys.size() + Integer.bitCount(mask);
                long saved = saved(totals[mask], count);
                Score score = new Score(count, saved, totals[mask] - saved);
                if (count > 0 && score.payment() <= budget && score.isBetterThan(best)) {
                    best = score;
                }
            }
            return best;
        }

        void assertValid(Combination combination, String description) {
            List<CombinationItem> chosen = combination.items();
            long saved = saved(chosen);
            assertThat(chosen).as(description).isNotEmpty().doesNotHaveDuplicates();
            assertThat(items).as(description).containsSubsequence(chosen);
            assertThat(chosen)
                    .as(description)
                    .containsAll(items.stream().filter(CombinationItem::isMustBuy).toList());
            assertThat(combination.price().savedAmount()).as(description).isEqualTo(saved);
            assertThat(combination.price().paymentAmount())
                    .as(description)
                    .isEqualTo(total(chosen) - saved)
                    .isLessThanOrEqualTo(budget);
        }

        private long saved(List<CombinationItem> chosen) {
            return saved(total(chosen), chosen.size());
        }

        private long saved(long total, int count) {
            long best = 0;
            for (CartCouponOffer coupon : coupons) {
                boolean isShort =
                        coupon.minAmount() != null && total < coupon.minAmount()
                                || coupon.minCount() != null && count < coupon.minCount();
                if (isShort) {
                    continue;
                }
                long saved =
                        coupon.discountAmount() != null
                                ? coupon.discountAmount()
                                : total * coupon.discountRate() / 100;
                if (coupon.maxDiscountAmount() != null) {
                    saved = Math.min(saved, coupon.maxDiscountAmount());
                }
                best = Math.max(best, Math.min(saved, total));
            }
            return best;
        }

        private static long total(List<CombinationItem> chosen) {
            return chosen.stream().mapToLong(CombinationItem::salePrice).sum();
        }

        static int count(List<CombinationItem> chosen) {
            return chosen.size();
        }

        static int categoryCount(List<CombinationItem> chosen) {
            return (int) chosen.stream().map(CombinationItem::category).distinct().count();
        }
    }
}
