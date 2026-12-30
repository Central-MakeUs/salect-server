package com.salect.combination.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 남은 분류에서 더 고를 수 있는 금액의 범위. 예산에 들 수 없는 조합을 미리 버리는 데 쓴다. */
final class ReachableTotals {

    /** i번째는 i번째부터 끝까지의 분류에서 고를 때, 고른 수와 할인율 합마다의 범위다. */
    private final List<Map<Score, Bounds>> boundsFrom;

    /**
     * @param options 분류마다 고를 수 있는 후보. 고르지 않는 {@link PartialPick#NONE}도 들어 있다.
     * @param count 모든 분류에서 고를 수
     * @param maxUnitPriceTotal 후보에 쓸 수 있는 가장 큰 단가 합계
     */
    ReachableTotals(List<List<PartialPick>> options, int count, long maxUnitPriceTotal) {
        List<Map<Score, Bounds>> reversed = new ArrayList<>();
        reversed.add(Map.of(Score.ZERO, Bounds.of(PartialPick.NONE)));
        for (int i = options.size() - 1; i >= 0; i--) {
            // 앞의 분류에서 모두 골라도 count개가 되지 않으면 쓸 일이 없다
            int minCount = count - i;
            Map<Score, Bounds> bounds = new HashMap<>();
            for (Map.Entry<Score, Bounds> rest : reversed.getLast().entrySet()) {
                for (PartialPick option : options.get(i)) {
                    Score score = rest.getKey().plus(option);
                    Bounds added = rest.getValue().plus(option);
                    if (score.count() >= minCount
                            && score.count() <= count
                            && added.minUnitPriceTotal <= maxUnitPriceTotal) {
                        bounds.merge(score, added, Bounds::union);
                    }
                }
            }
            reversed.add(bounds);
        }
        boundsFrom = reversed.reversed();
    }

    /** 기억하는 고른 수와 할인율 합의 가짓수. */
    int size() {
        return boundsFrom.stream().mapToInt(Map::size).sum();
    }

    /** 모든 분류에서 골라 ranges 중 하나에 들 수도 있는 할인율 합을 높은 것부터 준다. */
    List<Score> scores(List<AffordableRange> ranges) {
        return boundsFrom.getFirst().keySet().stream()
                .filter(score -> !fitting(ranges, score).isEmpty())
                .sorted(Comparator.comparingLong(Score::rate).reversed())
                .toList();
    }

    /** 모든 분류에서 골라 score가 되는 조합이 들 수도 있는 범위. */
    List<AffordableRange> fitting(List<AffordableRange> ranges, Score score) {
        Bounds bounds = boundsFrom(0, score);
        return bounds == null
                ? List.of()
                : ranges.stream().filter(range -> bounds.canFit(range, 0, 0)).toList();
    }

    /** categoryIndex번째 분류부터 골라 rest만큼 더할 수 있는 금액의 범위. 그렇게 고를 수 없으면 null이다. */
    Bounds boundsFrom(int categoryIndex, Score rest) {
        return boundsFrom.get(categoryIndex).get(rest);
    }

    /** 고른 수와 할인율 합. */
    record Score(int count, long rate) {

        static final Score ZERO = new Score(0, 0);

        Score plus(PartialPick option) {
            return new Score(count + option.count(), rate + option.rate());
        }

        Score minus(Score other) {
            return new Score(count - other.count, rate - other.rate);
        }
    }

    /** 만들 수 있는 가장 작은 단가 합계와 가장 큰 등급 할인 전 합계. 서로 다른 조합의 값일 수 있다. */
    record Bounds(long minUnitPriceTotal, long maxTotalBeforeGradeDiscount) {

        static Bounds of(PartialPick pick) {
            return new Bounds(pick.unitPriceTotal(), pick.totalBeforeGradeDiscount());
        }

        Bounds plus(PartialPick pick) {
            return new Bounds(
                    minUnitPriceTotal + pick.unitPriceTotal(),
                    maxTotalBeforeGradeDiscount + pick.totalBeforeGradeDiscount());
        }

        Bounds union(Bounds other) {
            return new Bounds(
                    Math.min(minUnitPriceTotal, other.minUnitPriceTotal),
                    Math.max(maxTotalBeforeGradeDiscount, other.maxTotalBeforeGradeDiscount));
        }

        /** false면 여기에 무엇을 더해도 range에 들 수 없다. true여도 들지 못할 수 있다. */
        boolean canFit(AffordableRange range, long totalBeforeGradeDiscount, long unitPriceTotal) {
            return unitPriceTotal + minUnitPriceTotal <= range.maxUnitPriceTotal()
                    && totalBeforeGradeDiscount + maxTotalBeforeGradeDiscount
                            >= range.minTotalBeforeGradeDiscount();
        }
    }
}
