package com.salect.product.dto;

import com.salect.global.common.validation.StorableText;
import com.salect.product.domain.PriceRecord;
import com.salect.product.domain.ProductText;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** 운영진이 관측한 상품 가격 하나. observedOn은 한국 날짜다. */
@CouponPriceWithinSalePrice
public record AdminPriceRecordItemRequest(
        @Size(max = 100) @StorableText String brand,
        @NotBlank @Size(max = 200) @StorableText String name,
        @NotNull @Min(1) @Max(PriceRecord.MAX_PRICE) Integer salePrice,
        @Min(1) Integer couponPrice,
        @NotNull LocalDate observedOn)
        implements PricedItem {

    // 검증과 저장이 모두 정리된 값을 보도록 여기서 정리한다
    public AdminPriceRecordItemRequest {
        brand = ProductText.normalizeBrand(brand);
        name = ProductText.normalize(name);
    }
}
