package com.salect.event.dto;

import com.salect.event.domain.CartCoupon;
import com.salect.event.domain.Event;
import com.salect.global.common.json.StrictBooleanDeserializer;
import com.salect.global.common.json.StrictIntegerDeserializer;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 등록할 장바구니 쿠폰 조건 하나. */
public record AdminCartCouponRequest(
        @NotNull @Pattern(regexp = Event.CODE_REGEX) String code,
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
                @Min(1)
                @Max(CartCoupon.MAX_AMOUNT)
                Integer minAmount,
        @JsonDeserialize(using = StrictIntegerDeserializer.class) @Min(1) @Max(CartCoupon.MAX_COUNT)
                Integer minCount,
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
                @Min(1)
                @Max(CartCoupon.MAX_AMOUNT)
                Integer discountAmount,
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
                @Min(1)
                @Max(CartCoupon.MAX_DISCOUNT_RATE)
                Integer discountRate,
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
                @Min(1)
                @Max(CartCoupon.MAX_AMOUNT)
                Integer maxDiscountAmount,
        @JsonDeserialize(using = StrictBooleanDeserializer.class) @NotNull Boolean isStackable,
        @JsonDeserialize(using = StrictInstantDeserializer.class) @NotNull Instant validFrom,
        @JsonDeserialize(using = StrictInstantDeserializer.class) @NotNull Instant validUntil) {

    @AssertTrue(message = "할인액과 할인율 중 하나만 있어야 합니다")
    public boolean isSingleDiscount() {
        return (discountAmount == null) != (discountRate == null);
    }

    @AssertTrue(message = "최대 할인액은 할인율이 있을 때만 쓸 수 있습니다")
    public boolean isMaxDiscountAllowed() {
        return maxDiscountAmount == null || discountRate != null;
    }

    @AssertTrue(message = Period.MESSAGE)
    public boolean isPeriodValid() {
        return Period.isValid(validFrom, validUntil);
    }
}
