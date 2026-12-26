package com.salect.combination.domain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 후보가 많을 때 상품 수가 가장 많은 조합을 동적 계획법으로 고른다. 수가 같으면 많이 아낀 쪽, 그다음 결제 금액이 작은 쪽이다.
 *
 * <p>단가 합계를 일정한 금액의 칸으로 나누고, 칸마다 상품이 가장 많은 조합 하나만 남긴다. 상품 수가 같으면 상품별로 많이 아낀 쪽이다. 등급 할인율은 모든 상품에 같아
 * 한 칸에 드는 조합의 등급 할인 전 합계는 서로 비슷하므로, 쿠폰 조건에 가까운지보다 아낀 금액을 먼저 본다.
 *
 * <p>등급 할인이 없고 단가가 모두 칸 단위로 나누어떨어지면 정답이다. 같은 칸의 조합은 합계가 같아서, 상품이 많은 쪽이 쿠폰 조건도 더 잘 채운다. 그 밖에는 근사다.
 * 같은 칸에서 버린 조합만 쿠폰 조건을 채우거나 예산에 들 수 있어, 더 좋은 조합을 놓치거나 예산에 드는 조합을 찾지 못할 수 있다. 남긴 조합의 실제 합계를 함께 두므로
 * 예산을 넘거나 조건을 못 채운 쿠폰을 쓰는 조합은 고르지 않는다.
 */
final class MaxCountKnapsack {

    private static final int MIN_UNIT = 100;
    private static final int MAX_UNITS = 100_000;
    private static final int UNREACHABLE = -1;

    private final BestCart best;
    private final CartTotals mustBuyTotals;

    /** 후보에 쓸 수 있는 가장 큰 단가 합계. */
    private final long maxTotal;

    /** 단가가 싼 것부터, 같으면 많이 아낀 것부터 둔다. */
    private final List<CombinationItem> candidates;

    private MaxCountKnapsack(
            CartDiscount discount,
            long budget,
            List<CombinationItem> mustBuys,
            List<CombinationItem> candidates) {
        this.best = new BestCart(discount, budget);
        this.mustBuyTotals = CartTotals.of(mustBuys);
        this.maxTotal =
                discount.maxAffordableTotal(
                                budget,
                                mustBuyTotals.plus(CartTotals.of(candidates)).unitPriceTotal())
                        - mustBuyTotals.unitPriceTotal();
        this.candidates = candidates.stream().sorted(CombinationItem.CHEAPEST_FIRST).toList();
    }

    /** 고정 상품과 함께 담을 후보를 고른다. 예산에 드는 조합이 없거나 고정 상품만 담는 것이 가장 좋으면 비어 있다. */
    static List<CombinationItem> pick(
            CartDiscount discount,
            long budget,
            List<CombinationItem> mustBuys,
            List<CombinationItem> candidates) {
        return new MaxCountKnapsack(discount, budget, mustBuys, candidates).pick();
    }

    private List<CombinationItem> pick() {
        List<CombinationItem> cheapest = pickCheapest();
        return cheapest.size() == candidates.size() ? cheapest : pickByUnits(cheapest);
    }

    /** 싼 것부터 담은 조합 중 가장 좋은 것. 칸으로 나누면 놓칠 수 있는 조합이라 실제 금액으로 따로 본다. */
    private List<CombinationItem> pickCheapest() {
        int bestCount = 0;
        CartTotals cart = CartTotals.EMPTY;
        offer(cart);
        for (int count = 1; count <= candidates.size(); count++) {
            cart = cart.plus(candidates.get(count - 1));
            if (offer(cart)) {
                bestCount = count;
            }
        }
        return candidates.subList(0, bestCount);
    }

    private List<CombinationItem> pickByUnits(List<CombinationItem> cheapest) {
        int unit = Math.toIntExact(Math.max(MIN_UNIT, Math.ceilDiv(maxTotal, MAX_UNITS)));
        int lastCell = Math.toIntExact(maxTotal / unit);
        int lastRemainder = (int) (maxTotal % unit);
        // 칸에 남긴 조합의 단가 합계는 (칸 번호 × unit + remainders)다
        int[] counts = new int[lastCell + 1];
        int[] remainders = new int[lastCell + 1];
        long[] savedAmounts = new long[lastCell + 1];
        long[] totalsBeforeGradeDiscount = new long[lastCell + 1];
        Arrays.fill(counts, UNREACHABLE);
        counts[0] = 0;
        // i번째 상품을 담으면서 바뀐 칸. 고른 조합을 되짚을 때 쓴다
        long[][] changedCells = new long[candidates.size()][];

        int highestCell = 0;
        for (int i = 0; i < candidates.size(); i++) {
            int price = candidates.get(i).unitPrice();
            if (price > maxTotal) {
                break;
            }
            int itemSaved = candidates.get(i).savedAmount();
            int priceBeforeGradeDiscount = candidates.get(i).priceBeforeGradeDiscount();
            int priceCells = price / unit;
            int priceRemainder = price % unit;
            long[] changed = new long[lastCell / Long.SIZE + 1];
            changedCells[i] = changed;
            // 같은 상품을 두 번 담지 않도록 큰 칸부터 본다
            for (int cell = Math.min(highestCell, lastCell - priceCells); cell >= 0; cell--) {
                if (counts[cell] == UNREACHABLE) {
                    continue;
                }
                int count = counts[cell] + 1;
                int nextCell = cell + priceCells;
                int remainder = remainders[cell] + priceRemainder;
                if (remainder >= unit) {
                    remainder -= unit;
                    nextCell++;
                }
                if (nextCell > lastCell || nextCell == lastCell && remainder > lastRemainder) {
                    continue;
                }
                long saved = savedAmounts[cell] + itemSaved;
                boolean isBetter =
                        count > counts[nextCell]
                                || count == counts[nextCell]
                                        && (saved > savedAmounts[nextCell]
                                                || saved == savedAmounts[nextCell]
                                                        && remainder < remainders[nextCell]);
                if (isBetter) {
                    counts[nextCell] = count;
                    remainders[nextCell] = remainder;
                    savedAmounts[nextCell] = saved;
                    totalsBeforeGradeDiscount[nextCell] =
                            totalsBeforeGradeDiscount[cell] + priceBeforeGradeDiscount;
                    changed[nextCell / Long.SIZE] |= 1L << nextCell;
                }
            }
            highestCell = (int) Math.min(lastCell, (long) highestCell + priceCells + 1);
        }

        long bestTotal = -1;
        for (int cell = 0; cell <= lastCell; cell++) {
            if (counts[cell] == UNREACHABLE) {
                continue;
            }
            long total = (long) cell * unit + remainders[cell];
            CartTotals cart =
                    new CartTotals(
                            totalsBeforeGradeDiscount[cell],
                            total,
                            savedAmounts[cell],
                            counts[cell]);
            if (offer(cart)) {
                bestTotal = total;
            }
        }
        return bestTotal < 0 ? cheapest : trace(changedCells, bestTotal, unit);
    }

    /** 합계가 total인 칸에서 시작해, 그 칸을 마지막으로 바꾼 상품을 하나씩 빼며 거슬러 올라간다. */
    private List<CombinationItem> trace(long[][] changedCells, long total, int unit) {
        List<CombinationItem> chosen = new ArrayList<>();
        long remaining = total;
        for (int i = candidates.size() - 1; i >= 0; i--) {
            int cell = (int) (remaining / unit);
            boolean isChanged =
                    changedCells[i] != null && (changedCells[i][cell / Long.SIZE] >> cell & 1) == 1;
            if (isChanged) {
                chosen.add(candidates.get(i));
                remaining -= candidates.get(i).unitPrice();
            }
        }
        return chosen;
    }

    private boolean offer(CartTotals chosen) {
        CartTotals cart = mustBuyTotals.plus(chosen);
        return best.offer(cart.itemCount(), cart);
    }
}
