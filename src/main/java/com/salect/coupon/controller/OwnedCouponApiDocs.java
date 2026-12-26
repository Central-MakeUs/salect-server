package com.salect.coupon.controller;

import com.salect.coupon.dto.OwnedCouponRequest;
import com.salect.coupon.dto.OwnedCouponResponse;
import com.salect.coupon.dto.OwnedCouponsResponse;
import com.salect.global.error.ErrorCode;
import com.salect.global.swagger.ApiErrorCodes;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;

/** 보유 쿠폰 API 문서. */
@Tag(name = "OwnedCoupon", description = "보유 쿠폰")
public interface OwnedCouponApiDocs {

    @Operation(
            summary = "보유 쿠폰 추가",
            description =
                    """
                    주문 전체에 쓰는 쿠폰 한 장을 추가하고 추가된 쿠폰을 준다. 같은 내용을 여러 장 추가할 수 있다.
                    만료된 쿠폰까지 세어 100개를 넘으면 P002다.

                    - name: 필수. 쿠폰 이름(1~50자). 앞뒤 공백은 지운다.
                    - discountAmount(1~100000000원), discountRate(1~100%): 둘 중 하나만 보낸다.
                    - minAmount: 최소 주문 금액(1~100000000원). minCount: 최소 상품 개수(1~100개).
                      조건이 없으면 보내지 않거나 null이나 0으로 보낸다. 0도 null로 저장되고 응답에 null로 나온다.
                    - maxDiscountAmount: 최대 할인액(1~100000000원). discountRate를 보낼 때만 함께 보낼 수 있다.
                    - validUntil: 필수. 2020-01-01~2100-12-31의 한국 날짜(yyyy-MM-dd)이고, 그날까지 쓸 수 있다.
                      이미 지난 날짜도 저장되고 목록의 expired에 나온다.

                    금액, 할인율, 개수는 JSON 정수만 받는다. 3.5나 "3"은 C001이다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.OWNED_COUPON_LIMIT_EXCEEDED})
    OwnedCouponResponse addOwnedCoupon(Long userId, OwnedCouponRequest request);

    @Operation(
            summary = "보유 쿠폰 조회",
            description =
                    """
                    내 쿠폰을 모두 준다. 만료일(validUntil) 당일까지는 usable이고, 한국 시각으로 다음 날 0시부터 expired다.
                    usable은 만료일이 가까운 순, expired는 최근에 만료된 순이다. 만료일이 같으면 나중에 추가한 것이 먼저다.""")
    OwnedCouponsResponse getOwnedCoupons(Long userId);

    @Operation(
            summary = "보유 쿠폰 수정",
            description =
                    """
                    보낸 값으로 쿠폰 전체를 바꾸고 바뀐 쿠폰을 준다. 보내지 않은 값은 비워지므로 바꾸지 않을 값도 함께 보낸다.
                    값의 기준은 추가와 같다. 만료된 쿠폰도 고칠 수 있다.
                    없는 쿠폰과 남의 쿠폰은 똑같이 P001이다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.OWNED_COUPON_NOT_FOUND})
    OwnedCouponResponse updateOwnedCoupon(Long userId, Long couponId, OwnedCouponRequest request);

    @Operation(
            summary = "보유 쿠폰 삭제",
            description =
                    """
                    한 번에 100개까지 지운다. 없는 쿠폰과 남의 쿠폰은 건너뛰고 204를 준다. 예: ids=1,2,3
                    만료된 쿠폰을 모두 지울 때는 목록의 expired에 있는 id를 보낸다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE})
    void deleteOwnedCoupons(Long userId, List<Long> ids);
}
