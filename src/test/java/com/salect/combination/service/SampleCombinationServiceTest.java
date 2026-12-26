package com.salect.combination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;

import com.salect.combination.domain.RecommendationStatus;
import com.salect.combination.domain.UnitPricing;
import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.combination.dto.SampleCombinationItemResponse;
import com.salect.combination.dto.SampleCombinationsResponse;
import com.salect.product.domain.PriceReliability;
import com.salect.product.service.PriceComparison;
import com.salect.support.MutableClock;
import com.salect.wishlist.domain.ProductCategory;
import jakarta.validation.Validation;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** 예시 상품이 없을 때의 상태와, 조건이 같은 상품의 순서를 확인한다. */
class SampleCombinationServiceTest {

    private final SampleCombinationInputReader inputReader =
            Mockito.mock(SampleCombinationInputReader.class);
    private final MutableClock clock = new MutableClock();
    private final SampleCombinationProperties properties =
            new SampleCombinationProperties(100_000, "");
    private final SampleCombinationService service =
            new SampleCombinationService(
                    new SampleProducts(
                            properties, Validation.buildDefaultValidatorFactory().getValidator()),
                    inputReader,
                    properties,
                    clock);

    @Test
    @DisplayName("보낸 상품도 예시 상품도 없으면 EMPTY_WISHLIST다")
    void recommend_withoutItems_isEmptyWishlist() {
        assertThat(recommend())
                .isEqualTo(
                        new SampleCombinationsResponse(
                                RecommendationStatus.EMPTY_WISHLIST,
                                clock.instant(),
                                100_000,
                                false,
                                false,
                                List.of()));
    }

    @Test
    @DisplayName("조건이 모두 같은 상품은 먼저 보낸 것부터 담는다")
    void recommend_equalItems_prefersFirst() {
        SampleCombinationsResponse response = recommend("니트", "바지");

        assertThat(response.combinations())
                .hasSize(3)
                .allSatisfy(
                        combination ->
                                assertThat(combination.items())
                                        .extracting(SampleCombinationItemResponse::requestIndex)
                                        .containsExactly(0));
    }

    /** 둘은 살 수 없는 60,000원짜리 상품들. */
    private SampleCombinationsResponse recommend(String... names) {
        given(inputReader.read(any(), eq(clock.instant())))
                .willAnswer(
                        invocation -> {
                            List<SampleItem> items = invocation.getArgument(0);
                            return new SampleCombinationInput(
                                    new UnitPricing(0),
                                    items,
                                    items.stream().map(item -> noRecord()).toList(),
                                    List.of());
                        });
        return service.recommend(
                List.of(names).stream()
                        .map(
                                name ->
                                        new SampleCombinationItemRequest(
                                                "브랜드", name, ProductCategory.TOP, 60_000, null))
                        .toList());
    }

    private static PriceComparison noRecord() {
        return new PriceComparison(PriceReliability.INSUFFICIENT, 0, null, null, null, null, null);
    }
}
