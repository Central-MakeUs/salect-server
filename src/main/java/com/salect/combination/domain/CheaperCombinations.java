package com.salect.combination.domain;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

/**
 * 저장한 조합보다 싸게 살 수 있는 같은 종류의 추천 조합. 회원의 지금 예산이 아니라 저장할 때의 예산으로 다시 추천해서 비교한다. 지금 위시리스트의 상품과 할인을 받는다.
 */
@RequiredArgsConstructor
public class CheaperCombinations {

    private static final long MIN_DIFFERENCE = 5_000;
    private static final long MIN_DIFFERENCE_PERCENT = 3;

    private final List<CombinationItem> items;
    private final CartDiscount discount;

    /** 다시 추천하는 데 오래 걸리므로, 예산이 같으면 한 번만 계산한다. */
    private final Map<Integer, Recommendation> recommendations = new HashMap<>();

    /**
     * 직접 고른 조합과 고정 상품만 담은 조합, 예산 없이 저장한 조합은 비교하지 않는다. 저장한 상품의 가격, 쿠폰, 등급이 그대로면 새 상품을 담아 더 싼 조합이 생겨도
     * 주지 않는다.
     *
     * @param current 저장한 조합에 남아 있는 상품을 지금 값으로 계산한 조합
     */
    public Optional<Combination> find(SavedCombination saved, Combination current) {
        Optional<CombinationKind> kind = recommendedKindOf(saved.getKind());
        if (kind.isEmpty()
                || saved.getBudget() == null
                || !saved.hasChangedPrice(current.expectedPricesById())) {
            return Optional.empty();
        }
        return recommendations
                .computeIfAbsent(
                        saved.getBudget(), budget -> Recommendation.of(budget, items, discount))
                .combinations()
                .stream()
                .filter(picked -> picked.kind() == kind.get())
                .filter(picked -> isCheaper(picked, current))
                .map(PickedCombination::combination)
                .findFirst();
    }

    private static Optional<CombinationKind> recommendedKindOf(SavedCombinationKind kind) {
        return switch (kind) {
            case MAX_DISCOUNT -> Optional.of(CombinationKind.MAX_DISCOUNT);
            case MAX_COUNT -> Optional.of(CombinationKind.MAX_COUNT);
            case VARIETY -> Optional.of(CombinationKind.VARIETY);
            case MUST_BUY_ONLY, CUSTOM -> Optional.empty();
        };
    }

    // 덜 담아서 싸진 조합은 그 종류의 목적에 맞지 않는다
    private static boolean isCheaper(PickedCombination picked, Combination current) {
        Combination candidate = picked.combination();
        if (!isCheaperEnough(candidate.price().paymentAmount(), current.price().paymentAmount())) {
            return false;
        }
        return switch (picked.kind()) {
            case MAX_DISCOUNT, MAX_COUNT -> candidate.items().size() >= current.items().size();
            case VARIETY -> candidate.categoryCount() >= current.categoryCount();
            case MUST_BUY_ONLY -> false;
        };
    }

    private static boolean isCheaperEnough(long candidateAmount, long currentAmount) {
        long difference = currentAmount - candidateAmount;
        if (difference <= 0) {
            return false;
        }
        return difference >= MIN_DIFFERENCE
                || difference * 100 >= currentAmount * MIN_DIFFERENCE_PERCENT;
    }
}
