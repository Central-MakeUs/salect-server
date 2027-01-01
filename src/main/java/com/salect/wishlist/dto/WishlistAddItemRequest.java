package com.salect.wishlist.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.salect.global.common.validation.StorableText;
import com.salect.product.domain.LineBreaks;
import com.salect.product.domain.PriceRecord;
import com.salect.product.domain.ProductText;
import com.salect.product.domain.TruncatedName;
import com.salect.product.dto.CouponPriceWithinSalePrice;
import com.salect.product.dto.PricedItem;
import com.salect.wishlist.domain.ProductCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/**
 * 캡처에서 읽은 상품 하나. 찍은 날짜를 모르면 capturedAt은 null이다. isColorGuessed는 name에서 정하므로 받지 않는다({@link
 * LineBreaks.JoinedName}).
 */
@CouponPriceWithinSalePrice
public record WishlistAddItemRequest(
        @Size(max = 100) @StorableText String brand,
        @Schema(
                        description =
                                "캡처에서 읽은 상품명. 화면에서 줄이 바뀐 자리에는 \\n을 넣어 보낸다."
                                        + " 서버가 붙일지 띄울지 정해 한 줄로 잇는다.")
                @NotBlank
                @Size(max = 200)
                @StorableText
                String name,
        ProductCategory category,
        @Size(max = 30) @StorableText String subCategory,
        @Schema(
                        description =
                                "상품 목록에 보이는 할인가. 쿠폰이 이미 적용된 가격이어도 그대로 보낸다."
                                        + " 원가, 카드 할인가, 쿠폰 할인액은 보내지 않는다.")
                @NotNull
                @Min(1)
                @Max(PriceRecord.MAX_PRICE)
                Integer salePrice,
        @Min(1) Integer couponPrice,
        @NotBefore("2020-01-01T00:00:00Z") Instant capturedAt,
        Boolean isManualInput,
        Boolean isEdited,
        @JsonIgnore Boolean isColorGuessed)
        implements PricedItem {

    // 검증과 저장이 모두 정리된 값을 보도록 여기서 정리한다
    public WishlistAddItemRequest {
        brand = ProductText.normalizeBrand(brand);
        LineBreaks.JoinedName joined = LineBreaks.join(name);
        name = TruncatedName.normalize(ProductText.normalize(joined.name()));
        isColorGuessed = joined.isColorGuessed();
        category = category == null ? ProductCategory.ETC : category;
        subCategory = subCategory == null || subCategory.isBlank() ? null : subCategory;
        isManualInput = isManualInput != null && isManualInput;
        isEdited = isEdited != null && isEdited;
    }

    public WishlistAddItemRequest(
            String brand,
            String name,
            ProductCategory category,
            String subCategory,
            Integer salePrice,
            Integer couponPrice,
            Instant capturedAt,
            Boolean isManualInput,
            Boolean isEdited) {
        this(
                brand,
                name,
                category,
                subCategory,
                salePrice,
                couponPrice,
                capturedAt,
                isManualInput,
                isEdited,
                null);
    }
}
