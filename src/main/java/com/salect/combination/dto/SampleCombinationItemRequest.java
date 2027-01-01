package com.salect.combination.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.salect.global.common.validation.StorableText;
import com.salect.product.domain.LineBreaks;
import com.salect.product.domain.MisreadWords;
import com.salect.product.domain.PriceRecord;
import com.salect.product.domain.ProductText;
import com.salect.product.dto.CouponPriceWithinSalePrice;
import com.salect.product.dto.PricedItem;
import com.salect.wishlist.domain.ProductCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 예시 조합에 넣을 상품 하나. 값의 규칙은 위시리스트에 담을 때와 같다. isColorGuessed는 name에서 정하므로 받지 않는다({@link
 * LineBreaks.JoinedName}).
 */
@CouponPriceWithinSalePrice
public record SampleCombinationItemRequest(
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
        @NotNull @Min(1) @Max(PriceRecord.MAX_PRICE) Integer salePrice,
        @Min(1) Integer couponPrice,
        @JsonIgnore Boolean isColorGuessed)
        implements PricedItem {

    // 검증과 비교가 모두 정리된 값을 보도록 여기서 정리한다
    public SampleCombinationItemRequest {
        brand = ProductText.normalizeBrand(brand);
        LineBreaks.JoinedName joined = LineBreaks.join(name);
        name = MisreadWords.correct(ProductText.normalize(joined.name()));
        isColorGuessed = joined.isColorGuessed() || Boolean.TRUE.equals(isColorGuessed);
        category = category == null ? ProductCategory.ETC : category;
    }

    public SampleCombinationItemRequest(
            String brand,
            String name,
            ProductCategory category,
            Integer salePrice,
            Integer couponPrice) {
        this(brand, name, category, salePrice, couponPrice, null);
    }

    public SampleCombinationItemRequest withCategory(ProductCategory category) {
        return new SampleCombinationItemRequest(
                brand, name, category, salePrice, couponPrice, isColorGuessed);
    }
}
