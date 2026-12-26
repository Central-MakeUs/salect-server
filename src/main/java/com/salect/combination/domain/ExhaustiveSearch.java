package com.salect.combination.domain;

import java.util.List;
import java.util.stream.IntStream;

/**
 * 후보의 모든 조합을 보고 가장 좋은 것을 고른다. 점수(상품 수나 분류 수)가 같으면 많이 아낀 쪽, 그다음 결제 금액이 작은 쪽이다.
 *
 * <p>후보가 하나 늘 때마다 두 배 느려지므로 {@link #MAX_CANDIDATES}개까지만 받는다.
 */
final class ExhaustiveSearch {

    static final int MAX_CANDIDATES = 20;

    private final BestCart best;
    private final long maxTotal;
    private final boolean isByCategory;

    /** 싼 것부터 둔다. 하나가 예산을 넘으면 그 뒤는 볼 필요가 없다. */
    private final List<CombinationItem> candidates;

    private final int[] prices;
    private final int[] itemSaved;
    private final int[] categoryBits;

    /** i번째부터 끝까지의 후보에 있는 분류. */
    private final int[] remainingCategoryBits;

    private int bestChosen;

    private ExhaustiveSearch(
            CartDiscount discount,
            long budget,
            List<CombinationItem> mustBuys,
            List<CombinationItem> candidates,
            boolean isByCategory) {
        if (candidates.size() > MAX_CANDIDATES) {
            throw new IllegalArgumentException("후보가 너무 많다: " + candidates.size());
        }
        this.best = new BestCart(discount, budget);
        this.isByCategory = isByCategory;
        this.candidates = candidates.stream().sorted(CombinationItem.CHEAPEST_FIRST).toList();
        this.prices = this.candidates.stream().mapToInt(CombinationItem::unitPrice).toArray();
        this.itemSaved = this.candidates.stream().mapToInt(CombinationItem::savedAmount).toArray();
        this.categoryBits =
                this.candidates.stream().mapToInt(ExhaustiveSearch::categoryBit).toArray();
        this.remainingCategoryBits = new int[prices.length + 1];
        for (int i = prices.length - 1; i >= 0; i--) {
            remainingCategoryBits[i] = remainingCategoryBits[i + 1] | categoryBits[i];
        }

        long mustBuyTotal = Combination.totalOf(mustBuys);
        this.maxTotal =
                discount.maxAffordableTotal(budget, mustBuyTotal + Combination.totalOf(candidates));
        int mustBuyCategoryBits =
                mustBuys.stream()
                        .mapToInt(ExhaustiveSearch::categoryBit)
                        .reduce(0, (left, right) -> left | right);
        visit(
                0,
                0,
                mustBuyTotal,
                Combination.savedAmountOf(mustBuys),
                mustBuys.size(),
                mustBuyCategoryBits);
    }

    /** 고정 상품과 함께 담을 후보를 고른다. 예산에 드는 조합이 없거나 고정 상품만 담는 것이 가장 좋으면 비어 있다. */
    static List<CombinationItem> byCount(
            CartDiscount discount,
            long budget,
            List<CombinationItem> mustBuys,
            List<CombinationItem> candidates) {
        return new ExhaustiveSearch(discount, budget, mustBuys, candidates, false).chosen();
    }

    /** {@link #byCount}와 같고, 상품 수 대신 서로 다른 분류의 수를 점수로 쓴다. */
    static List<CombinationItem> byCategory(
            CartDiscount discount,
            long budget,
            List<CombinationItem> mustBuys,
            List<CombinationItem> candidates) {
        return new ExhaustiveSearch(discount, budget, mustBuys, candidates, true).chosen();
    }

    private void visit(int from, int chosen, long total, long saved, int count, int categories) {
        if (best.offer(score(count, categories), total, saved, count)) {
            bestChosen = chosen;
        }
        for (int i = from; i < prices.length; i++) {
            long nextTotal = total + prices[i];
            int maxScore = score(count + prices.length - i, categories | remainingCategoryBits[i]);
            if (nextTotal > maxTotal || !best.canBeat(maxScore)) {
                return;
            }
            visit(
                    i + 1,
                    chosen | 1 << i,
                    nextTotal,
                    saved + itemSaved[i],
                    count + 1,
                    categories | categoryBits[i]);
        }
    }

    private int score(int count, int categories) {
        return isByCategory ? Integer.bitCount(categories) : count;
    }

    private List<CombinationItem> chosen() {
        return IntStream.range(0, prices.length)
                .filter(i -> (bestChosen >> i & 1) == 1)
                .mapToObj(candidates::get)
                .toList();
    }

    private static int categoryBit(CombinationItem item) {
        return 1 << item.category().ordinal();
    }
}
