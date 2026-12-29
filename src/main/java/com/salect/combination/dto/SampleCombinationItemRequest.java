package com.salect.combination.dto;

import com.salect.global.common.validation.StorableText;
import com.salect.product.domain.MisreadWords;
import com.salect.product.domain.PriceRecord;
import com.salect.product.domain.ProductText;
import com.salect.product.dto.CouponPriceWithinSalePrice;
import com.salect.product.dto.PricedItem;
import com.salect.wishlist.domain.ProductCategory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 예시 조합에 넣을 상품 하나. 값의 규칙은 위시리스트에 담을 때와 같다. */
@CouponPriceWithinSalePrice
public record SampleCombinationItemRequest(
        @Size(max = 100) @StorableText String brand,
        @NotBlank @Size(max = 200) @StorableText String name,
        ProductCategory category,
        @NotNull @Min(1) @Max(PriceRecord.MAX_PRICE) Integer salePrice,
        @Min(1) Integer couponPrice)
        implements PricedItem {

    // 검증과 비교가 모두 정리된 값을 보도록 여기서 정리한다
    public SampleCombinationItemRequest {
        brand = ProductText.normalizeBrand(brand);
        name = MisreadWords.correct(ProductText.normalize(name));
        category = category == null ? ProductCategory.ETC : category;
    }
}
