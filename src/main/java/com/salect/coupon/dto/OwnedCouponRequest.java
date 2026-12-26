package com.salect.coupon.dto;

import com.salect.coupon.domain.OwnedCoupon;
import com.salect.global.common.json.StrictIntegerDeserializer;
import com.salect.global.common.validation.StorableText;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 추가하거나 고칠 쿠폰의 전체 값. 최소 주문 금액과 최소 상품 개수의 0은 조건 없음(null)으로 바꾼다. */
@SingleDiscount
public record OwnedCouponRequest(
        @NotBlank @Size(max = OwnedCoupon.MAX_NAME_LENGTH) @StorableText String name,
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
                @Schema(nullable = true)
                @Min(1)
                @Max(OwnedCoupon.MAX_AMOUNT)
                Integer discountAmount,
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
                @Schema(nullable = true)
                @Min(1)
                @Max(OwnedCoupon.MAX_DISCOUNT_RATE)
                Integer discountRate,
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
                @Schema(nullable = true)
                @Min(0)
                @Max(OwnedCoupon.MAX_AMOUNT)
                Integer minAmount,
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
                @Schema(nullable = true)
                @Min(0)
                @Max(OwnedCoupon.MAX_COUNT)
                Integer minCount,
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
                @Schema(nullable = true)
                @Min(1)
                @Max(OwnedCoupon.MAX_AMOUNT)
                Integer maxDiscountAmount,
        @JsonDeserialize(using = DateOnlyDeserializer.class)
                @NotNull
                @DateRange(min = "2020-01-01", max = "2100-12-31")
                LocalDate validUntil) {

    // 검증과 저장이 모두 정리된 값을 보도록 여기서 정리한다
    public OwnedCouponRequest {
        name = name == null ? null : name.strip();
        minAmount = zeroToNull(minAmount);
        minCount = zeroToNull(minCount);
    }

    private static Integer zeroToNull(Integer minimum) {
        return minimum != null && minimum == 0 ? null : minimum;
    }
}
