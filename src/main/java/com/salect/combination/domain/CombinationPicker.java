package com.salect.combination.domain;

import com.salect.wishlist.domain.ProductCategory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;

/** 예산 안에서 목적별로 가장 좋은 조합을 고른다. 고정 상품은 항상 넣는다. */
@RequiredArgsConstructor
public class CombinationPicker {

    /** 실제 할인율이 높은 순, 상품별로 많이 아낀 순, 단가가 싼 순. 모두 같으면 원래 순서(최근에 담은 순)를 지킨다. */
    private static final Comparator<CombinationItem> BY_DISCOUNT =
            Comparator.comparingInt(CombinationItem::discountRate)
                    .thenComparingInt(CombinationItem::savedAmount)
                    .reversed()
                    .thenComparingInt(CombinationItem::unitPrice);

    /** 많이 아낀 쪽, 결제 금액이 작은 쪽 순으로 크다. */
    private static final Comparator<Combination> BY_PRICE =
            Comparator.comparingLong((Combination combination) -> combination.price().savedAmount())
                    .thenComparingLong(combination -> -combination.price().paymentAmount());

    private static final Comparator<Combination> BY_COUNT =
            Comparator.comparingInt((Combination combination) -> combination.items().size())
                    .thenComparing(BY_PRICE);

    private static final Comparator<Combination> BY_CATEGORY =
            Comparator.comparingLong(CombinationPicker::categoryCount).thenComparing(BY_PRICE);

    private final CartDiscount discount;

    /**
     * 예산에 드는 조합이 하나도 없으면 비어 있다. 고정 상품만 담은 금액은 예산 안이어야 한다.
     *
     * @param items 위시리스트 순서(고정 상품 먼저, 그다음 최근에 담은 순)의 상품. 조합의 상품도 이 순서로 준다.
     */
    public Optional<RecommendedCombinations> pick(List<CombinationItem> items, long budget) {
        List<CombinationItem> mustBuys = items.stream().filter(CombinationItem::isMustBuy).toList();
        List<CombinationItem> candidates =
                items.stream().filter(item -> !item.isMustBuy()).toList();

        Combination byDiscount = combine(items, pickByDiscount(mustBuys, candidates, budget));
        Combination byCount = combine(items, pickByCount(mustBuys, candidates, budget));
        Combination byCategory =
                combine(
                        items,
                        ExhaustiveSearch.byCategory(
                                discount, budget, mustBuys, narrowForVariety(candidates)));
        // 후보가 많으면 최다 구매는 근사고 종류 고르게는 후보를 줄여서 보므로, 다른 목적의 조합이 더 좋을 수 있다
        Combination maxCount = best(BY_COUNT, byCount, byCategory, byDiscount);
        if (maxCount.items().isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(
                new RecommendedCombinations(
                        byDiscount.items().isEmpty() ? maxCount : byDiscount,
                        maxCount,
                        best(BY_CATEGORY, byCategory, byCount, byDiscount)));
    }

    /** 똑같이 좋으면 앞에 있는 조합을 준다. */
    private static Combination best(
            Comparator<Combination> comparator, Combination first, Combination... others) {
        Combination best = first;
        for (Combination other : others) {
            if (comparator.compare(other, best) > 0) {
                best = other;
            }
        }
        return best;
    }

    private static long categoryCount(Combination combination) {
        return combination.items().stream().map(CombinationItem::category).distinct().count();
    }

    private List<CombinationItem> pickByCount(
            List<CombinationItem> mustBuys, List<CombinationItem> candidates, long budget) {
        return candidates.size() <= ExhaustiveSearch.MAX_CANDIDATES
                ? ExhaustiveSearch.byCount(discount, budget, mustBuys, candidates)
                : MaxCountKnapsack.pick(discount, budget, mustBuys, candidates);
    }

    /** 모든 조합을 볼 수 있는 수로 줄인다. 분류마다 단가가 가장 싼 상품을 먼저 남기고, 나머지는 할인율이 높은 순으로 채운다. */
    private static List<CombinationItem> narrowForVariety(List<CombinationItem> candidates) {
        if (candidates.size() <= ExhaustiveSearch.MAX_CANDIDATES) {
            return candidates;
        }
        Map<ProductCategory, CombinationItem> cheapest = new EnumMap<>(ProductCategory.class);
        for (CombinationItem candidate : candidates) {
            cheapest.merge(
                    candidate.category(),
                    candidate,
                    BinaryOperator.minBy(CombinationItem.CHEAPEST_FIRST));
        }
        return Stream.concat(cheapest.values().stream(), candidates.stream().sorted(BY_DISCOUNT))
                .distinct()
                .limit(ExhaustiveSearch.MAX_CANDIDATES)
                .toList();
    }

    private List<CombinationItem> pickByDiscount(
            List<CombinationItem> mustBuys, List<CombinationItem> candidates, long budget) {
        long total = Combination.totalOf(mustBuys);
        int count = mustBuys.size();
        List<CombinationItem> chosen = new ArrayList<>();
        for (CombinationItem candidate : candidates.stream().sorted(BY_DISCOUNT).toList()) {
            long nextTotal = total + candidate.unitPrice();
            if (nextTotal - discount.discountAmount(nextTotal, count + 1) <= budget) {
                chosen.add(candidate);
                total = nextTotal;
                count++;
            }
        }
        return chosen;
    }

    private Combination combine(List<CombinationItem> items, List<CombinationItem> chosen) {
        Set<CombinationItem> included = new HashSet<>(chosen);
        return Combination.of(
                items.stream().filter(item -> item.isMustBuy() || included.contains(item)).toList(),
                discount);
    }
}
