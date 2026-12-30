package com.salect.combination.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ExpectedPriceSplitterTest {

    @Test
    @DisplayName("주문 쿠폰의 할인을 단가 비율로 나눠 뺀다")
    void split_proportionally() {
        assertThat(split(5_000, 80_000, 20_000)).containsExactly(76_000, 19_000);
    }

    @Test
    @DisplayName("남는 원은 나머지가 큰 상품이 아니라 단가가 가장 비싼 상품에서 모두 뺀다")
    void split_leftover_goesToMostExpensive() {
        // 몫은 501.5, 250.75, 250.75원이라 2원이 남는다
        assertThat(split(1_003, 20_000, 10_000, 10_000)).containsExactly(19_497, 9_750, 9_750);
        // 몫은 1.6, 3.3, 5.1원이라 1원이 남고, 나머지는 첫 상품이 가장 크다
        assertThat(split(10, 160, 330, 510)).containsExactly(159, 327, 504);
    }

    @Test
    @DisplayName("단가가 가장 비싼 상품이 여럿이면 그중 앞 상품에서 남는 원을 모두 뺀다")
    void split_sameMostExpensive_prefersFirst() {
        assertThat(split(1_001, 10_000, 10_000, 10_000)).containsExactly(9_665, 9_667, 9_667);
        // 몫은 200.2, 400.4, 400.4원이라 1원이 남는다
        assertThat(split(1_001, 5_000, 10_000, 10_000)).containsExactly(4_800, 9_599, 9_600);
    }

    @Test
    @DisplayName("가장 비싼 상품이 0원이 되고도 남으면 다음으로 비싼 상품에서 뺀다")
    void split_mostExpensiveBecomesFree_movesToNext() {
        assertThat(split(29, 10, 10, 10)).containsExactly(0, 0, 1);
        // 몫은 0.8, 0.8, 0.8, 1.6원이라 3원이 남고, 마지막 상품에서는 1원만 더 뺄 수 있다
        assertThat(split(4, 1, 1, 1, 2)).containsExactly(0, 0, 1, 0);
    }

    @Test
    @DisplayName("쿠폰을 쓰지 않으면 단가 그대로다")
    void split_withoutDiscount_isUnitPrice() {
        assertThat(split(0, 10_000, 0)).containsExactly(10_000, 0);
        assertThat(split(0)).isEmpty();
        assertThat(split(0, 0, 0)).containsExactly(0, 0);
    }

    @Test
    @DisplayName("500개가 모두 1억 원이고 전부 할인돼도 넘치지 않는다")
    void split_hugeTotal_doesNotOverflow() {
        int[] unitPrices = new int[500];
        Arrays.fill(unitPrices, 100_000_000);

        assertThat(ExpectedPriceSplitter.split(unitPrices, 50_000_000_000L)).containsOnly(0);
        assertThat(sum(ExpectedPriceSplitter.split(unitPrices, 49_999_999_999L))).isEqualTo(1);
    }

    @Test
    @DisplayName("무작위 입력에서 합은 항상 결제 금액과 같고, 음수나 단가보다 큰 값이 없고, 남는 원은 비싼 상품부터 뺀다")
    void split_random_keepsSum() {
        Random random = new Random(20261226L);
        for (int round = 0; round < 20_000; round++) {
            int bound = random.nextBoolean() ? 5 : 1_000_000;
            int[] unitPrices = random.ints(1 + random.nextInt(12), 0, bound).toArray();
            long total = sum(unitPrices);
            long discount = random.nextLong(total + 1);

            int[] prices = ExpectedPriceSplitter.split(unitPrices, discount);

            String description = Arrays.toString(unitPrices) + " - " + discount;
            assertThat(sum(prices)).as(description).isEqualTo(total - discount);
            for (int i = 0; i < prices.length; i++) {
                assertThat(prices[i]).as(description).isBetween(0, unitPrices[i]);
            }
            assertLeftoverFromMostExpensive(unitPrices, discount, prices);
        }
    }

    /** 1원 미만을 버린 몫보다 더 뺀 상품이 있으면, 그보다 비싼 상품(같으면 앞 상품)은 모두 0원이어야 한다. */
    private static void assertLeftoverFromMostExpensive(
            int[] unitPrices, long discount, int[] prices) {
        long total = Math.max(1, sum(unitPrices));
        for (int i = 0; i < prices.length; i++) {
            long share = discount * unitPrices[i] / total;
            long extra = unitPrices[i] - share - prices[i];
            String description = Arrays.toString(unitPrices) + " - " + discount;
            assertThat(extra).as(description).isNotNegative();
            for (int j = 0; extra > 0 && j < prices.length; j++) {
                if (unitPrices[j] > unitPrices[i] || unitPrices[j] == unitPrices[i] && j < i) {
                    assertThat(prices[j]).as(description).isZero();
                }
            }
        }
    }

    private static int[] split(long discount, int... unitPrices) {
        return ExpectedPriceSplitter.split(unitPrices, discount);
    }

    private static long sum(int[] prices) {
        return Arrays.stream(prices).asLongStream().sum();
    }
}
