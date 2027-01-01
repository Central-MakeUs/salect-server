package com.salect.combination.service;

import com.salect.event.service.CartCouponService;
import com.salect.pricing.service.GradeDiscountProperties;
import com.salect.product.service.CurrentPrice;
import com.salect.product.service.PriceComparison;
import com.salect.product.service.PriceHistoryKey;
import com.salect.product.service.PriceHistoryService;
import com.salect.product.service.ProductService;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.service.CategoryFillService;
import com.salect.wishlist.service.CategoryTarget;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 예시 조합 계산에 필요한 가격 비교와 쿠폰, 앱이 읽지 못한 분류를 읽기 전용 트랜잭션 하나로 읽는다. 상품과 가격 기록을 만들지 않는다. */
@Service
@RequiredArgsConstructor
class SampleCombinationInputReader {

    private final ProductService productService;
    private final PriceHistoryService priceHistoryService;
    private final CategoryFillService categoryFillService;
    private final CartCouponService cartCouponService;
    private final GradeDiscountProperties gradeDiscountProperties;

    @Transactional(readOnly = true)
    public SampleCombinationInput read(List<SampleItem> items, Instant now) {
        List<PriceHistoryKey> keys =
                productService.findPriceHistoryKeys(
                        items.stream().map(SampleItem::candidate).toList(),
                        items.stream()
                                .filter(SampleItem::canRename)
                                .map(SampleItem::candidate)
                                .collect(Collectors.toSet()));
        return new SampleCombinationInput(
                gradeDiscountProperties.unitPricingOf(null),
                fillCategories(items, keys),
                compare(items, keys, now),
                cartCouponService.getValidAt(now));
    }

    private List<SampleItem> fillCategories(List<SampleItem> items, List<PriceHistoryKey> keys) {
        List<ProductCategory> categories =
                categoryFillService.fill(
                        IntStream.range(0, items.size())
                                .mapToObj(
                                        i ->
                                                new CategoryTarget(
                                                        items.get(i).candidate(),
                                                        items.get(i).canRename(),
                                                        keys.get(i).productId(),
                                                        items.get(i).product().category()))
                                .toList());
        return IntStream.range(0, items.size())
                .mapToObj(i -> items.get(i).withCategory(categories.get(i)))
                .toList();
    }

    // 찍은 날짜를 모르는 상품을 담을 때처럼 지금 가격으로 본다
    private List<PriceComparison> compare(
            List<SampleItem> items, List<PriceHistoryKey> keys, Instant now) {
        return priceHistoryService.compareAll(
                IntStream.range(0, items.size())
                        .mapToObj(
                                i ->
                                        new CurrentPrice(
                                                keys.get(i),
                                                items.get(i).product().salePrice(),
                                                now))
                        .toList());
    }
}
