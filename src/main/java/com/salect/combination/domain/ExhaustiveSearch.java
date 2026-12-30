package com.salect.combination.domain;

import java.util.List;
import java.util.stream.IntStream;

/**
 * 후보의 모든 조합을 보고 가장 좋은 것을 고른다. 상품 수가 가장 많은 쪽, 같으면 많이 아낀 쪽, 그다음 결제 금액이 작은 쪽이다.
 *
 * <p>후보가 하나 늘 때마다 두 배 느려지므로 {@link #MAX_CANDIDATES}개까지만 받는다.
 */
final class ExhaustiveSearch {

    static final int MAX_CANDIDATES = 20;

    private final BestCart best;
    private final long maxUnitPriceTotal;
    private final int minItemCount;

    /** 싼 것부터 둔다. 하나가 예산을 넘으면 그 뒤는 볼 필요가 없다. */
    private final List<CombinationItem> candidates;

    private final int[] prices;
    private int bestChosen;

    private ExhaustiveSearch(
            CartDiscount discount,
            long budget,
            List<CombinationItem> mustBuys,
            List<CombinationItem> candidates,
            int minItemCount) {
        if (candidates.size() > MAX_CANDIDATES) {
            throw new IllegalArgumentException("후보가 너무 많다: " + candidates.size());
        }
        this.minItemCount = minItemCount;
        this.best = new BestCart(discount, budget);
        this.candidates = candidates.stream().sorted(CombinationItem.CHEAPEST_FIRST).toList();
        this.prices = this.candidates.stream().mapToInt(CombinationItem::unitPrice).toArray();
        CartTotals mustBuyTotals = CartTotals.of(mustBuys);
        this.maxUnitPriceTotal =
                discount.maxAffordableTotal(
                        budget, mustBuyTotals.plus(CartTotals.of(candidates)).unitPriceTotal());
        visit(0, 0, mustBuyTotals);
    }

    /**
     * 고정 상품과 함께 담을 후보를 고른다. 예산에 드는 조합이 없거나 고정 상품만 담는 것이 가장 좋으면 비어 있다.
     *
     * @param minItemCount 고정 상품을 넣어 이보다 적게 담은 조합은 필요 없으므로 모두 보지는 않는다.
     */
    static List<CombinationItem> pick(
            CartDiscount discount,
            long budget,
            List<CombinationItem> mustBuys,
            List<CombinationItem> candidates,
            int minItemCount) {
        return new ExhaustiveSearch(discount, budget, mustBuys, candidates, minItemCount).chosen();
    }

    private void visit(int from, int chosen, CartTotals cart) {
        if (best.offer(cart)) {
            bestChosen = chosen;
        }
        for (int i = from; i < prices.length; i++) {
            int maxItemCount = cart.itemCount() + prices.length - i;
            if (cart.unitPriceTotal() + prices[i] > maxUnitPriceTotal
                    || maxItemCount < minItemCount
                    || !best.canBeat(maxItemCount)) {
                return;
            }
            visit(i + 1, chosen | 1 << i, cart.plus(candidates.get(i)));
        }
    }

    private List<CombinationItem> chosen() {
        return IntStream.range(0, prices.length)
                .filter(i -> (bestChosen >> i & 1) == 1)
                .mapToObj(candidates::get)
                .toList();
    }
}
