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
    @DisplayName("남는 원은 나머지가 큰 상품부터 1원씩 뺀다")
    void split_leftover_goesToLargestRemainder() {
        // 몫은 1.6, 3.3, 5.1원이라 1원이 남고 첫 상품의 나머지가 가장 크다
        assertThat(split(10, 160, 330, 510)).containsExactly(158, 327, 505);
    }

    @Test
    @DisplayName("나머지가 같으면 앞에 있는 상품부터 뺀다")
    void split_sameRemainder_prefersFirst() {
        assertThat(split(1_000, 10_000, 10_000, 10_000)).containsExactly(9_666, 9_667, 9_667);
        assertThat(split(1_001, 10_000, 10_000, 10_000)).containsExactly(9_666, 9_666, 9_667);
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
    @DisplayName("무작위 입력에서 합은 항상 결제 금액과 같고, 음수나 단가보다 큰 값이 없다")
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
        }
    }

    private static int[] split(long discount, int... unitPrices) {
        return ExpectedPriceSplitter.split(unitPrices, discount);
    }

    private static long sum(int[] prices) {
        return Arrays.stream(prices).asLongStream().sum();
    }
}
