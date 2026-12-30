package com.salect.combination.domain;

import java.util.Arrays;
import java.util.Comparator;

/**
 * 분류를 하나씩 보면서 지금까지 고른 후보들. 금액에 고정 상품은 넣지 않는다.
 *
 * @param indexes 후보 목록에서의 위치. 작은 것부터 둔다.
 */
record PartialPick(int[] indexes, long totalBeforeGradeDiscount, long unitPriceTotal, long rate) {

    static final PartialPick NONE = new PartialPick(new int[0], 0, 0, 0);

    /** 고른 수가 같을 때, 한쪽에만 있는 후보 중 가장 앞의 후보를 고른 쪽이 먼저다. */
    static final Comparator<PartialPick> EARLIER_FIRST =
            (left, right) -> Arrays.compare(left.indexes, right.indexes);

    /** 등급 할인 전 합계가 큰 순, 단가 합계가 작은 순, 앞의 후보를 고른 순. 수십만 번 비교하므로 직접 쓴다. */
    static final Comparator<PartialPick> LARGEST_FIRST =
            (left, right) -> {
                if (left.totalBeforeGradeDiscount != right.totalBeforeGradeDiscount) {
                    return Long.compare(
                            right.totalBeforeGradeDiscount, left.totalBeforeGradeDiscount);
                }
                return left.unitPriceTotal != right.unitPriceTotal
                        ? Long.compare(left.unitPriceTotal, right.unitPriceTotal)
                        : EARLIER_FIRST.compare(left, right);
            };

    static PartialPick of(CombinationItem item, int index) {
        return new PartialPick(
                new int[] {index},
                item.priceBeforeGradeDiscount(),
                item.unitPrice(),
                item.discountRate());
    }

    PartialPick withoutRate() {
        return new PartialPick(indexes, totalBeforeGradeDiscount, unitPriceTotal, 0);
    }

    PartialPick withRateAtLeast(long minRate) {
        return new PartialPick(
                indexes, totalBeforeGradeDiscount, unitPriceTotal, Math.max(rate, minRate));
    }

    int count() {
        return indexes.length;
    }

    /** 다른 분류에서 고른 것을 더한다. 등급 할인 전 합계는 maxTotalBeforeGradeDiscount까지만 센다. */
    PartialPick plus(PartialPick other, long maxTotalBeforeGradeDiscount) {
        return new PartialPick(
                merge(indexes, other.indexes),
                Math.min(
                        maxTotalBeforeGradeDiscount,
                        totalBeforeGradeDiscount + other.totalBeforeGradeDiscount),
                unitPriceTotal + other.unitPriceTotal,
                rate + other.rate);
    }

    /** 단가 합계와 순서가 모두 같거나 나은지. */
    boolean isCheaperAndEarlierThan(PartialPick other) {
        return unitPriceTotal <= other.unitPriceTotal && EARLIER_FIRST.compare(this, other) <= 0;
    }

    private static int[] merge(int[] left, int[] right) {
        if (right.length == 0) {
            return left;
        }
        int[] merged = Arrays.copyOf(left, left.length + right.length);
        System.arraycopy(right, 0, merged, left.length, right.length);
        Arrays.sort(merged);
        return merged;
    }
}
