package com.salect.combination.domain;

import java.util.Arrays;
import java.util.Comparator;
import java.util.stream.IntStream;

/** 주문 쿠폰의 할인을 단가 비율로 나눠 상품별 추가 할인 예상가를 구한다. */
final class ExpectedPriceSplitter {

    private ExpectedPriceSplitter() {}

    /**
     * 예상가의 합은 항상 단가 합계에서 할인을 뺀 값과 같다. 1원 미만을 버려서 남는 원은 나머지가 큰 상품부터, 같으면 앞 상품부터 1원씩 뺀다.
     *
     * @param couponDiscount 단가 합계를 넘지 않아야 한다.
     */
    static int[] split(int[] unitPrices, long couponDiscount) {
        int[] prices = unitPrices.clone();
        if (couponDiscount == 0) {
            return prices;
        }
        long total = Arrays.stream(unitPrices).asLongStream().sum();
        long[] remainders = new long[prices.length];
        long leftover = couponDiscount;
        for (int i = 0; i < prices.length; i++) {
            // 상품 500개가 모두 1억 원이고 전부 할인돼도 5 × 10^18이라 long을 넘지 않는다
            long weighted = couponDiscount * unitPrices[i];
            long share = weighted / total;
            remainders[i] = weighted % total;
            prices[i] -= (int) share;
            leftover -= share;
        }
        IntStream.range(0, prices.length)
                .boxed()
                .sorted(Comparator.comparingLong((Integer i) -> remainders[i]).reversed())
                .limit(leftover)
                .forEach(i -> prices[i]--);
        return prices;
    }
}
