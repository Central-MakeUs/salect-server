package com.salect.combination.domain;

import com.salect.pricing.domain.CartCouponOffer;
import com.salect.pricing.domain.CouponSource;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import lombok.RequiredArgsConstructor;

/**
 * 조합에 쓴 행사 쿠폰이 끝난 뒤 같은 예산으로 담을 수 있는 수. 그 쿠폰보다 늦게 끝나는 쿠폰만으로 다시 추천해서 센다. 추천할 때와 같은 예산, 상품, 할인을 받는다.
 */
@RequiredArgsConstructor
public class AfterCouponEnds {

    private final Integer budget;
    private final List<CombinationItem> items;
    private final CartDiscount discount;

    /** 다시 추천하는 데 오래 걸리므로, 끝나는 시각이 같으면 한 번만 계산한다. */
    private final Map<Instant, Recommendation> recommendations = new HashMap<>();

    /** 최다 상품 수. 최다 구매가 아니거나, 행사 쿠폰을 쓰지 않았거나, 쿠폰이 끝나면 예산에 드는 조합이 없으면 null이다. */
    public Integer itemCount(PickedCombination picked) {
        return count(picked, CombinationKind.MAX_COUNT, combination -> combination.items().size());
    }

    /** 다시 고른 최다 종류의 분류 수. 최다 종류가 아니거나, 행사 쿠폰을 쓰지 않았거나, 쿠폰이 끝나면 예산에 드는 조합이 없으면 null이다. */
    public Integer categoryCount(PickedCombination picked) {
        return count(picked, CombinationKind.VARIETY, Combination::categoryCount);
    }

    private Integer count(
            PickedCombination picked, CombinationKind kind, ToIntFunction<Combination> counter) {
        CartCouponOffer coupon = picked.combination().price().coupon();
        if (picked.kind() != kind || coupon == null || coupon.source() != CouponSource.EVENT) {
            return null;
        }
        // 후보가 많으면 근사로 골라, 쿠폰이 줄었는데 더 많이 담은 조합이 나올 수 있다
        int now = counter.applyAsInt(picked.combination());
        return recommendations
                .computeIfAbsent(coupon.validUntil(), this::recommendAfter)
                .combinations()
                .stream()
                .filter(after -> after.kind() == kind)
                .findFirst()
                .map(after -> Math.min(now, counter.applyAsInt(after.combination())))
                .orElse(null);
    }

    private Recommendation recommendAfter(Instant end) {
        return Recommendation.of(budget, items, discount.endingAfter(end));
    }
}
