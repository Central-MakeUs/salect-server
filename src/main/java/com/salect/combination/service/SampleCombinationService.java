package com.salect.combination.service;

import com.salect.combination.domain.Combination;
import com.salect.combination.domain.PickedCombination;
import com.salect.combination.domain.Recommendation;
import com.salect.combination.dto.AppliedCartCouponResponse;
import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.combination.dto.SampleCombinationResponse;
import com.salect.combination.dto.SampleCombinationsResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 보낸 상품과 예시 상품으로 예시 조합을 계산한다. 계산은 트랜잭션 밖에서 하고 아무것도 저장하지 않는다. */
@Service
@RequiredArgsConstructor
public class SampleCombinationService {

    private final SampleProducts sampleProducts;
    private final SampleCombinationInputReader inputReader;
    private final SampleCombinationProperties properties;
    private final Clock clock;

    public SampleCombinationsResponse recommend(List<SampleCombinationItemRequest> requested) {
        Instant now = clock.instant();
        SampleCombinationInput input = inputReader.read(sampleProducts.fill(requested), now);
        Recommendation recommendation =
                Recommendation.of(
                        properties.budget(),
                        input.toCombinationItems(properties.budget()),
                        input.toCartDiscount());
        return new SampleCombinationsResponse(
                recommendation.status(),
                now,
                properties.budget(),
                input.isCartCouponAvailable(),
                recommendation.isSameForAllKinds(),
                recommendation.combinations().stream()
                        .map(picked -> toResponse(picked, input))
                        .toList());
    }

    private SampleCombinationResponse toResponse(
            PickedCombination picked, SampleCombinationInput input) {
        Combination combination = picked.combination();
        long paymentAmount = combination.price().paymentAmount();
        return new SampleCombinationResponse(
                picked.kind(),
                paymentAmount,
                combination.price().savedAmount(),
                properties.budget() - paymentAmount,
                AppliedCartCouponResponse.from(combination.price().coupon()),
                input.toItemResponses(combination));
    }
}
