package com.salect.wishlist.dto;

import com.salect.product.domain.ProductText;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.domain.WishlistItem;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** 캡처에서 읽은 상품 하나. */
@CouponPriceWithinSalePrice
public record WishlistAddItemRequest(
        @Size(max = 100) @StorableText String brand,
        @NotBlank @Size(max = 200) @StorableText String name,
        ProductCategory category,
        @Size(max = 30) @StorableText String subCategory,
        @NotNull @Min(1) @Max(WishlistItem.MAX_PRICE) Integer salePrice,
        @Min(1) Integer couponPrice,
        @NotNull @NotBefore("2020-01-01T00:00:00Z") Instant capturedAt,
        Boolean isManualInput) {

    // 검증과 저장이 모두 정리된 값을 보도록 여기서 정리한다
    public WishlistAddItemRequest {
        brand = emptyToNull(ProductText.normalize(brand));
        name = ProductText.normalize(name);
        category = category == null ? ProductCategory.ETC : category;
        subCategory = subCategory == null || subCategory.isBlank() ? null : subCategory;
        isManualInput = isManualInput != null && isManualInput;
    }

    private static String emptyToNull(String text) {
        return text == null || text.isEmpty() ? null : text;
    }
}
