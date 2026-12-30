package com.salect.combination.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;

import com.salect.combination.domain.RecommendationStatus;
import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.combination.dto.SampleCombinationItemResponse;
import com.salect.combination.dto.SampleCombinationsResponse;
import com.salect.event.domain.CartCoupon;
import com.salect.pricing.domain.UnitPricing;
import com.salect.product.domain.PriceReliability;
import com.salect.product.service.PriceComparison;
import com.salect.support.MutableClock;
import com.salect.wishlist.domain.ProductCategory;
import jakarta.validation.Validation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private final List<CartCoupon> coupons = new ArrayList<>();
    private final Map<String, PriceComparison> comparisons = new HashMap<>();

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
        // 예산으로 둘을 함께 살 수 없다
        SampleCombinationsResponse response =
                recommend(
                        item("니트", ProductCategory.TOP, 60_000, null),
                        item("바지", ProductCategory.TOP, 60_000, null));

        assertThat(response.combinations())
                .hasSize(3)
                .allSatisfy(
                        combination ->
                                assertThat(combination.items())
                                        .extracting(SampleCombinationItemResponse::requestIndex)
                                        .containsExactly(0));
    }

    @Test
    @DisplayName("예시 상품이 섞이지 않으면 가장 싼 상품도 고정하지 않는다")
    void recommend_withoutSamples_doesNotPin() {
        // 양말을 빼고 둘만 담아야 쿠폰을 쓰므로, 고정하지 않으면 세 조합 모두 양말이 없다
        addCoupon(100_000, 5_000);
        comparisons.put("니트", discounted());
        comparisons.put("바지", discounted());
        SampleCombinationsResponse response =
                recommend(
                        item("양말", ProductCategory.ACCESSORY, 10_000, null),
                        item("니트", ProductCategory.TOP, 50_000, null),
                        item("바지", ProductCategory.PANTS, 50_000, null));

        assertThat(response.combinations())
                .hasSize(3)
                .allSatisfy(
                        combination ->
                                assertThat(combination.items())
                                        .extracting(SampleCombinationItemResponse::requestIndex)
                                        .containsExactly(1, 2));
    }

    private SampleCombinationsResponse recommend(SampleCombinationItemRequest... requested) {
        given(inputReader.read(any(), eq(clock.instant())))
                .willAnswer(
                        invocation -> {
                            List<SampleItem> items = invocation.getArgument(0);
                            return new SampleCombinationInput(
                                    new UnitPricing(0),
                                    items,
                                    items.stream()
                                            .map(
                                                    item ->
                                                            comparisons.getOrDefault(
                                                                    item.product().name(),
                                                                    noRecord()))
                                            .toList(),
                                    coupons);
                        });
        return service.recommend(List.of(requested));
    }

    private static SampleCombinationItemRequest item(
            String name, ProductCategory category, int salePrice, Integer couponPrice) {
        return new SampleCombinationItemRequest("브랜드", name, category, salePrice, couponPrice);
    }

    private void addCoupon(int minAmount, int discountAmount) {
        CartCoupon coupon = new CartCoupon(1L, "coupon");
        coupon.change(
                minAmount,
                null,
                discountAmount,
                null,
                null,
                true,
                clock.instant(),
                clock.instant(),
                clock.instant());
        coupons.add(coupon);
    }

    private static PriceComparison discounted() {
        return new PriceComparison(PriceReliability.OBSERVED, 2, 60_000, null, 60_000, null, 16);
    }

    private static PriceComparison noRecord() {
        return new PriceComparison(PriceReliability.INSUFFICIENT, 0, null, null, null, null, null);
    }
}
