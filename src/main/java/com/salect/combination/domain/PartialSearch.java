package com.salect.combination.domain;

import com.salect.combination.domain.ReachableTotals.Bounds;
import com.salect.combination.domain.ReachableTotals.Score;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 고른 수와 할인율 합을 정해 놓고, 분류를 하나씩 더하면서 예산에 드는 가장 좋은 조합을 찾는다. 예산에 들 수 없거나 다른 조합보다 좋을 수 없는 조합은 버린다.
 *
 * <p>최소 금액이 있는 쿠폰은 합계가 커야 유리해서, 상품이 많으면 버리지 못하는 조합이 수십만 개가 될 수 있다. 이때는 합계가 고르게 퍼지도록 솎아 내므로 근사다.
 */
final class PartialSearch {

    /** 분류 하나를 더할 때마다 남기는 조합의 수. 할인율 합이 여러 가지면 나눠 쓴다. */
    private static final int MAX_PARTIALS = 300;

    /** 할인율 합이 아무리 여러 가지여도 저마다 남기는 수. */
    private static final int MIN_PARTIALS_PER_SCORE = 10;

    /** 추천 한 번에 만들어 볼 조합의 수. 시간으로 끊으면 같은 입력에도 결과가 달라질 수 있다. */
    static final long MAX_VISITS = 150_000;

    private final Comparator<PartialPick> bestFirst;
    private final long maxVisits;
    private long visits;
    private boolean isThinned;

    PartialSearch(Comparator<PartialPick> bestFirst, long maxVisits) {
        this.maxVisits = maxVisits;
        this.bestFirst = bestFirst;
    }

    /** 이만큼 보았으면 더 좋은 조합을 찾는 일을 그만둔다. */
    boolean isLimitReached() {
        return visits >= maxVisits;
    }

    /** 마지막으로 찾을 때 솎아 냈는지. 그랬으면 찾지 못했어도 예산에 드는 조합이 있을 수 있다. */
    boolean isThinned() {
        return isThinned;
    }

    long visits() {
        return visits;
    }

    /** 고른 수와 할인율 합이 target이고 금액이 ranges 중 하나에 드는 조합에서 가장 좋은 것. */
    Optional<PartialPick> find(
            List<List<PartialPick>> options,
            ReachableTotals reachable,
            Score target,
            List<AffordableRange> ranges) {
        isThinned = false;
        List<AffordableRange> fitting = reachable.fitting(ranges, target);
        if (fitting.isEmpty()) {
            return Optional.empty();
        }
        // 쿠폰 조건을 모두 채운 뒤로는 등급 할인 전 합계가 더 커도 같다
        long enough =
                fitting.stream()
                        .mapToLong(AffordableRange::minTotalBeforeGradeDiscount)
                        .max()
                        .orElseThrow();
        Map<Score, List<PartialPick>> partials = Map.of(Score.ZERO, List.of(PartialPick.NONE));
        for (int i = 0; i < options.size(); i++) {
            partials =
                    addCategory(
                            partials, options.get(i), reachable, i + 1, target, fitting, enough);
            if (i < options.size() - 1) {
                int limit =
                        Math.max(
                                MIN_PARTIALS_PER_SCORE,
                                MAX_PARTIALS / Math.max(1, partials.size()));
                partials.replaceAll((score, picks) -> thin(removeWorse(picks), limit));
            }
        }
        return partials.getOrDefault(target, List.of()).stream().min(bestFirst);
    }

    private Map<Score, List<PartialPick>> addCategory(
            Map<Score, List<PartialPick>> partials,
            List<PartialPick> options,
            ReachableTotals reachable,
            int nextCategory,
            Score target,
            List<AffordableRange> ranges,
            long enough) {
        Map<Score, List<PartialPick>> next = new HashMap<>();
        for (Map.Entry<Score, List<PartialPick>> group : partials.entrySet()) {
            for (PartialPick option : options) {
                Score score = group.getKey().plus(option);
                Bounds bounds = reachable.boundsFrom(nextCategory, target.minus(score));
                visits += bounds == null ? 1 : group.getValue().size();
                if (bounds == null) {
                    continue;
                }
                for (PartialPick partial : group.getValue()) {
                    if (canFit(bounds, ranges, partial, option)) {
                        next.computeIfAbsent(score, key -> new ArrayList<>())
                                .add(partial.plus(option, enough));
                    }
                }
            }
        }
        return next;
    }

    private static boolean canFit(
            Bounds bounds, List<AffordableRange> ranges, PartialPick partial, PartialPick option) {
        long before = partial.totalBeforeGradeDiscount() + option.totalBeforeGradeDiscount();
        long total = partial.unitPriceTotal() + option.unitPriceTotal();
        for (AffordableRange range : ranges) {
            if (bounds.canFit(range, before, total)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 고른 수와 할인율 합이 같은 조합에서, 쿠폰 조건을 더 채우지도 않고 더 싸지도 않고 앞의 상품을 고르지도 않은 것을 버린다. 셋 중 하나라도 나으면 나머지 분류를
     * 더했을 때 더 좋을 수 있다.
     */
    private static List<PartialPick> removeWorse(List<PartialPick> picks) {
        picks.sort(PartialPick.LARGEST_FIRST);
        List<PartialPick> kept = new ArrayList<>();
        // 뒤의 조합은 등급 할인 전 합계가 크지 않으므로 나머지 둘만 비교한다. 다른 것에 밀린 조합은 비교할 필요가 없다
        List<PartialPick> rivals = new ArrayList<>();
        for (PartialPick pick : picks) {
            if (!isWorseThanAny(rivals, pick)) {
                rivals.removeIf(pick::isCheaperAndEarlierThan);
                rivals.add(pick);
                kept.add(pick);
            }
        }
        return kept;
    }

    private static boolean isWorseThanAny(List<PartialPick> rivals, PartialPick pick) {
        for (PartialPick rival : rivals) {
            if (rival.isCheaperAndEarlierThan(pick)) {
                return true;
            }
        }
        return false;
    }

    /** 등급 할인 전 합계를 같은 간격으로 나눠 칸마다 하나씩 남긴다. picks는 그 합계가 큰 것부터다. */
    private List<PartialPick> thin(List<PartialPick> picks, int limit) {
        if (picks.size() <= limit) {
            return picks;
        }
        isThinned = true;
        long max = picks.getFirst().totalBeforeGradeDiscount();
        long range = max - picks.getLast().totalBeforeGradeDiscount();
        List<PartialPick> kept = new ArrayList<>();
        long lastCell = -1;
        for (PartialPick pick : picks) {
            long cell = (max - pick.totalBeforeGradeDiscount()) * (limit - 1) / Math.max(1, range);
            if (cell != lastCell) {
                kept.add(pick);
                lastCell = cell;
            }
        }
        return kept;
    }
}
