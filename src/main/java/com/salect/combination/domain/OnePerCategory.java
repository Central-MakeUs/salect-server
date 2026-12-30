package com.salect.combination.domain;

import com.salect.combination.domain.ReachableTotals.Score;
import com.salect.wishlist.domain.ProductCategory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 고정 상품이 없는 분류에서 많아야 하나씩 골라 분류가 가장 많은 조합을 찾는다. 수가 같으면 할인율 합이 높은 쪽, 그다음 결제 금액이 작은 쪽, 그다음 목록에서 앞에 있는
 * 상품을 고른 쪽이다.
 *
 * <p>최소 금액이 있는 쿠폰을 쓰지 않는 조합은 정답을 바로 찾는다. 그 쿠폰으로 더 좋아지는 조합은 {@link PartialSearch}가 정한 만큼만 찾아보고,
 * 그때까지의 가장 좋은 답을 준다. 예산을 넘는 조합은 고르지 않는다.
 */
final class OnePerCategory {

    /**
     * 찾을 때 이보다 낮은 할인율은 이 값으로 본다. 최저가 기록이 아주 싸면 할인율이 -10억까지 내려가, 그대로 더하면 할인율 합의 가짓수가 끝없이 늘어 메모리가
     * 모자란다.
     */
    private static final long MIN_RATE = -1_000;

    private static final Comparator<PartialPick> CHEAPEST_FIRST =
            Comparator.comparingLong(PartialPick::unitPriceTotal);
    private static final Comparator<PartialPick> HIGHEST_RATE_FIRST =
            Comparator.comparingLong(PartialPick::rate).reversed().thenComparing(CHEAPEST_FIRST);

    private final CartDiscount discount;
    private final long budget;
    private final CartTotals mustBuyTotals;
    private final List<CombinationItem> candidates;

    /** 고정 상품이 없는 분류마다 고를 수 있는 후보. 고르지 않는 {@link PartialPick#NONE}도 넣는다. */
    private final List<List<PartialPick>> options;

    /** options에서 아주 낮은 할인율을 {@link #MIN_RATE}로 본 것. */
    private final List<List<PartialPick>> searchOptions;

    /** options에서 할인율을 모두 0으로 본 것. 할인율을 따지지 않고 예산에 드는 조합이 있는지 볼 때 쓴다. */
    private final List<List<PartialPick>> optionsWithoutRate;

    private final Comparator<PartialPick> bestFirst =
            Comparator.comparingLong(PartialPick::rate)
                    .reversed()
                    .thenComparingLong(this::paymentAmountOf)
                    .thenComparing(PartialPick.EARLIER_FIRST);
    private final PartialSearch search;
    private int maxReachableSize;

    OnePerCategory(
            CartDiscount discount,
            long budget,
            List<CombinationItem> mustBuys,
            List<CombinationItem> candidates,
            long maxVisits) {
        this.search = new PartialSearch(bestFirst, maxVisits);
        this.discount = discount;
        this.budget = budget;
        this.mustBuyTotals = CartTotals.of(mustBuys);
        this.candidates = candidates;
        this.options = optionsByCategory(mustBuys, candidates);
        this.searchOptions =
                options.stream()
                        .map(
                                picks ->
                                        picks.stream()
                                                .map(pick -> pick.withRateAtLeast(MIN_RATE))
                                                .toList())
                        .toList();
        this.optionsWithoutRate =
                options.stream()
                        .map(picks -> picks.stream().map(PartialPick::withoutRate).toList())
                        .toList();
    }

    /** 한 번에 기억한 할인율 합의 가짓수 중 가장 큰 것. */
    int maxReachableSize() {
        return maxReachableSize;
    }

    /** 지금까지 만들어 본 조합의 수. */
    long visits() {
        return search.visits();
    }

    /** 고정 상품과 함께 담을 후보를 고른다. 고정 상품만 담는 것이 가장 좋으면 빈 목록이고, 예산에 드는 조합을 찾지 못하면 Optional이 비어 있다. */
    Optional<List<CombinationItem>> pick() {
        // 상한에 닿아도 이보다 나쁜 답을 주지 않으려고 먼저 구한다
        List<PartialPick> basics =
                Stream.of(CHEAPEST_FIRST, HIGHEST_RATE_FIRST)
                        .flatMap(order -> pickFirstOfEach(order).stream())
                        .toList();
        for (int count = options.size(); count > 0; count--) {
            int current = count;
            Optional<PartialPick> best =
                    findBest(
                            count,
                            basics.stream().filter(pick -> pick.count() == current).min(bestFirst));
            if (best.isPresent()) {
                return Optional.of(
                        Arrays.stream(best.get().indexes()).mapToObj(candidates::get).toList());
            }
        }
        return mustBuyTotals.itemCount() == 0 ? Optional.empty() : Optional.of(List.of());
    }

    /** 분류마다 order에서 가장 앞인 상품을 싼 것부터 담아, 예산에 드는 것 중 분류가 가장 많은 조합. */
    private Optional<PartialPick> pickFirstOfEach(Comparator<PartialPick> order) {
        List<PartialPick> picks =
                options.stream()
                        .map(
                                category ->
                                        category.stream()
                                                .filter(option -> option.count() > 0)
                                                .min(order)
                                                .orElseThrow())
                        .sorted(CHEAPEST_FIRST)
                        .toList();
        Optional<PartialPick> affordable = Optional.empty();
        PartialPick pick = PartialPick.NONE;
        for (PartialPick next : picks) {
            pick = pick.plus(next, Long.MAX_VALUE);
            if (paymentAmountOf(pick) <= budget) {
                affordable = Optional.of(pick);
            }
        }
        return affordable;
    }

    /** 후보 count개를 담는 가장 좋은 조합. 찾지 못하거나 상한에 닿으면 그때까지의 가장 좋은 답이고, 처음 답은 basic이다. */
    private Optional<PartialPick> findBest(int count, Optional<PartialPick> basic) {
        List<AffordableRange> ranges = affordableRanges(count);
        List<AffordableRange> unconditional =
                ranges.stream().filter(range -> !range.hasMinimum()).toList();
        long maxUnitPriceTotal =
                ranges.stream().mapToLong(AffordableRange::maxUnitPriceTotal).max().orElseThrow();
        ReachableTotals withoutRate =
                new ReachableTotals(optionsWithoutRate, count, maxUnitPriceTotal);
        boolean isAlwaysAffordable =
                !withoutRate.fitting(unconditional, new Score(count, 0)).isEmpty();
        Optional<PartialPick> known = basic;
        if (!isAlwaysAffordable) {
            if (search.isLimitReached()) {
                return known;
            }
            // 쿠폰의 최소 금액을 채워야만 예산에 든다. 그런 조합이 없으면 할인율까지 따져 볼 필요가 없다
            known = better(known, findIgnoringRate(withoutRate, count, ranges));
            if (known.isEmpty() && !search.isThinned()) {
                return known;
            }
        }

        ReachableTotals reachable = new ReachableTotals(searchOptions, count, maxUnitPriceTotal);
        maxReachableSize = Math.max(maxReachableSize, reachable.size());
        List<Score> scores = reachable.scores(ranges);
        if (scores.isEmpty()) {
            return known;
        }
        if (!search.isLimitReached()) {
            Optional<PartialPick> best = find(reachable, scores.getFirst(), ranges);
            if (best.isPresent()) {
                return better(best, known);
            }
        }
        if (isAlwaysAffordable) {
            // 솎아 낼 일이 없어 금방 끝나는 정답이라 상한에 닿았어도 구한다
            Score score = reachable.scores(unconditional).getFirst();
            known = better(known, find(reachable, score, unconditional));
        }
        long knownRate = known.map(PartialPick::rate).orElse(Long.MIN_VALUE);
        for (Score score : scores.subList(1, scores.size())) {
            if (score.rate() < knownRate || search.isLimitReached()) {
                break;
            }
            Optional<PartialPick> best = find(reachable, score, ranges);
            if (best.isPresent()) {
                return better(best, known);
            }
        }
        return known;
    }

    private Optional<PartialPick> find(
            ReachableTotals reachable, Score target, List<AffordableRange> ranges) {
        return search.find(searchOptions, reachable, target, ranges).map(this::withActualTotals);
    }

    /** 할인율이 얼마든 예산에 드는 조합 하나. */
    private Optional<PartialPick> findIgnoringRate(
            ReachableTotals withoutRate, int count, List<AffordableRange> ranges) {
        return search.find(optionsWithoutRate, withoutRate, new Score(count, 0), ranges)
                .map(this::withActualTotals);
    }

    /** 찾을 때 일부만 센 등급 할인 전 합계와 바꿔 본 할인율을 실제 값으로 되돌린다. */
    private PartialPick withActualTotals(PartialPick pick) {
        return Arrays.stream(pick.indexes())
                .mapToObj(i -> PartialPick.of(candidates.get(i), i))
                .reduce(PartialPick.NONE, (left, right) -> left.plus(right, Long.MAX_VALUE));
    }

    private Optional<PartialPick> better(Optional<PartialPick> left, Optional<PartialPick> right) {
        return Stream.concat(left.stream(), right.stream()).min(bestFirst);
    }

    /** 고정 상품과 후보 count개를 담을 때, 후보의 금액이 들어야 하는 범위. */
    private List<AffordableRange> affordableRanges(int count) {
        long upperBound = mustBuyTotals.plus(CartTotals.of(candidates)).unitPriceTotal();
        return discount
                .affordableRanges(budget, mustBuyTotals.itemCount() + count, upperBound)
                .stream()
                .map(range -> range.minus(mustBuyTotals))
                .toList();
    }

    private long paymentAmountOf(PartialPick pick) {
        CartTotals cart =
                mustBuyTotals.plus(
                        new CartTotals(
                                pick.totalBeforeGradeDiscount(),
                                pick.unitPriceTotal(),
                                pick.count()));
        return cart.unitPriceTotal() - discount.discountAmount(cart);
    }

    private static List<List<PartialPick>> optionsByCategory(
            List<CombinationItem> mustBuys, List<CombinationItem> candidates) {
        Set<ProductCategory> mustBuyCategories =
                mustBuys.stream().map(CombinationItem::category).collect(Collectors.toSet());
        Map<ProductCategory, List<PartialPick>> options = new EnumMap<>(ProductCategory.class);
        for (int i = 0; i < candidates.size(); i++) {
            CombinationItem candidate = candidates.get(i);
            if (!mustBuyCategories.contains(candidate.category())) {
                options.computeIfAbsent(
                                candidate.category(),
                                category -> new ArrayList<>(List.of(PartialPick.NONE)))
                        .add(PartialPick.of(candidate, i));
            }
        }
        return List.copyOf(options.values());
    }
}
