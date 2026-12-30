package com.salect.wishlist.dto;

import com.salect.global.common.validation.StorableText;
import com.salect.product.domain.PriceRecord;
import com.salect.product.domain.ProductText;
import com.salect.wishlist.domain.ProductCategory;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 고칠 값만 담는다. 보내지 않은 값(null)은 그대로 둔다. */
public record WishlistUpdateRequest(
        @Size(min = 1, max = 200) @StorableText String name,
        @Min(1) @Max(PriceRecord.MAX_PRICE) Integer salePrice,
        @Size(max = 50) @StorableText String optionText,
        Boolean isMustBuy,
        ProductCategory category) {

    public WishlistUpdateRequest {
        name = ProductText.normalize(name);
    }
}
