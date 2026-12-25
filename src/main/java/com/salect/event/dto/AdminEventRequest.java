package com.salect.event.dto;

import com.salect.event.domain.Event;
import com.salect.global.common.validation.StorableText;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 등록할 행사의 전체 값. 쿠폰이 없으면 빈 목록을 보낸다. */
public record AdminEventRequest(
        @NotBlank @Size(max = 100) @StorableText String name,
        @JsonDeserialize(using = StrictInstantDeserializer.class) @NotNull Instant startsAt,
        @JsonDeserialize(using = StrictInstantDeserializer.class) @NotNull Instant endsAt,
        @NotNull @Size(max = Event.MAX_COUPONS)
                List<@NotNull @Valid AdminCartCouponRequest> coupons) {

    @AssertTrue(message = Period.MESSAGE)
    public boolean isPeriodValid() {
        return Period.isValid(startsAt, endsAt);
    }

    @AssertTrue(message = "쿠폰 코드가 겹칩니다")
    public boolean isCouponCodeUnique() {
        if (coupons == null) {
            return true;
        }
        List<String> codes =
                coupons.stream()
                        .filter(Objects::nonNull)
                        .map(AdminCartCouponRequest::code)
                        .filter(Objects::nonNull)
                        .toList();
        return codes.stream().distinct().count() == codes.size();
    }
}
