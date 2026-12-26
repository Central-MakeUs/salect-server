package com.salect.combination.domain;

import java.util.List;
import java.util.Optional;

/** 예산과 상품으로 정한 추천 상태와 조합. 상품이 어디에서 왔는지는 모른다. */
public record Recommendation(
        RecommendationStatus status,
        boolean isSameForAllKinds,
        List<PickedCombination> combinations) {

    /** 예산을 정하지 않았으면 budget은 null이다. 조합의 상품은 items와 같은 순서다. */
    public static Recommendation of(
            Integer budget, List<CombinationItem> items, CartDiscount discount) {
        if (budget == null) {
            return withoutCombination(RecommendationStatus.BUDGET_REQUIRED);
        }
        if (items.isEmpty()) {
            return withoutCombination(RecommendationStatus.EMPTY_WISHLIST);
        }
        Combination mustBuys =
                Combination.of(
                        items.stream().filter(CombinationItem::isMustBuy).toList(), discount);
        if (mustBuys.price().paymentAmount() > budget) {
            return new Recommendation(
                    RecommendationStatus.MUST_BUY_OVER_BUDGET,
                    false,
                    List.of(new PickedCombination(CombinationKind.MUST_BUY_ONLY, mustBuys)));
        }
        Optional<RecommendedCombinations> picked =
                new CombinationPicker(discount).pick(items, budget);
        if (picked.isEmpty()) {
            return withoutCombination(RecommendationStatus.NO_AFFORDABLE_COMBINATION);
        }
        RecommendedCombinations combinations = picked.get();
        return new Recommendation(
                RecommendationStatus.RECOMMENDED,
                combinations.isAllSame(),
                List.of(
                        new PickedCombination(
                                CombinationKind.MAX_DISCOUNT, combinations.maxDiscount()),
                        new PickedCombination(CombinationKind.MAX_COUNT, combinations.maxCount()),
                        new PickedCombination(CombinationKind.VARIETY, combinations.variety())));
    }

    private static Recommendation withoutCombination(RecommendationStatus status) {
        return new Recommendation(status, false, List.of());
    }
}
