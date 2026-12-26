package com.salect.combination.controller;

import com.salect.combination.dto.CombinationPreviewRequest;
import com.salect.combination.dto.CombinationPreviewResponse;
import com.salect.combination.dto.CombinationRecommendationsResponse;
import com.salect.global.error.ErrorCode;
import com.salect.global.swagger.ApiErrorCodes;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** 조합 API 문서. */
@Tag(name = "Combination", description = "조합")
public interface CombinationApiDocs {

    @Operation(
            summary = "추천 조합 조회",
            description =
                    """
                    저장된 예산과 위시리스트로 추천 조합을 계산한다. 부를 때마다 새로 계산하고 저장하지 않는다.

                    금액은 다음 순서로 계산한 예상 금액이라 실제 결제 금액과 다를 수 있다.
                    1. 상품마다 위시리스트의 couponPrice에서 시작한다. couponPrice가 null이면 salePrice다.
                    2. 상품마다 무신사 등급 할인을 뺀다. 등급을 선택하지 않았으면 빼지 않는다.
                    3. 조건을 채우는 행사 쿠폰과 보유 쿠폰 중 가장 많이 깎아 주는 한 장을 뺀다.
                       minAmount는 등급 할인을 빼기 전인 1의 합계로, minCount는 상품 수로 본다.
                       할인율 쿠폰의 할인액은 등급 할인을 뺀 2의 합계로 계산한다.
                    할인액은 단계마다 1원 미만을 버린다.
                    - paymentAmount: 3까지 뺀 예상 결제 금액이다.
                    - savedAmount: salePrice의 합계에서 paymentAmount를 뺀 값이다.
                    - items의 expectedPrice: 3의 쿠폰 할인을 상품에 나눠 뺀 추가 할인 예상가다.
                      모두 더하면 항상 paymentAmount와 같다.
                    - cheapestSalePrice: 할인을 빼지 않은 salePrice 중 가장 싼 값이다.

                    status는 위에서부터 먼저 맞는 값이다.
                    - BUDGET_REQUIRED: 예산을 정하지 않았다. budget과 wishlist.remainingBudget은 null이고
                      combinations는 비어 있다.
                    - EMPTY_WISHLIST: 담은 상품이 없다. cheapestSalePrice는 null, combinations는 비어 있다.
                    - MUST_BUY_OVER_BUDGET: 고정 상품만 사도 예산을 넘는다. combinations는 MUST_BUY_ONLY 1개이고,
                      remainingBudget은 넘은 금액만큼 음수다.
                    - NO_AFFORDABLE_COMBINATION: 고정 상품이 없고 예산 안에 드는 조합이 없다. combinations는 비어 있다.
                    - RECOMMENDED: 추천했다. combinations는 MAX_DISCOUNT, MAX_COUNT, VARIETY 순서로 항상 3개다.
                      모두 고정 상품을 포함하고 예산을 넘지 않는다.

                    kind
                    - MAX_DISCOUNT(최대 할인): 위시리스트의 priceComparison.discountRate가 높은 상품부터 예산이 찰 때까지
                      담는다. discountRate가 null이면 0으로 본다. 같으면 상품 쿠폰과 등급 할인으로 많이 아낀 상품부터다.
                      고정 상품이 없고 하나도 담지 못하면 MAX_COUNT와 같은 조합이다.
                    - MAX_COUNT(최다 구매): 상품 수가 가장 많다.
                    - VARIETY(종류 고르게): 서로 다른 category가 가장 많다. ETC도 하나로 센다.
                    - MUST_BUY_ONLY: 고정 상품만 담았다. status가 MUST_BUY_OVER_BUDGET일 때만 나온다.

                    MAX_COUNT와 VARIETY는 수가 같으면 많이 아낀 쪽, 그다음 결제 금액이 작은 쪽이다.
                    고정하지 않은 상품이 20개를 넘으면 빨리 계산하려고 근사로 골라, 더 좋은 조합이 있을 수 있다.
                    그래도 MAX_COUNT의 상품 수와 VARIETY의 분류 수는 함께 준 다른 조합보다 적지 않다.
                    같은 조합이어도 3개를 모두 주고, 셋의 상품이 모두 같으면 isSameForAllKinds가 true다.

                    - cartCoupon: 3에서 쓴 쿠폰이다. 쓰지 않았으면 null이다. 할인액이 같으면 행사 쿠폰,
                      그다음 만료일이 가까운 보유 쿠폰을 쓴다.
                      source가 EVENT(행사 쿠폰)면 name이 null이고, OWNED(보유 쿠폰)면 collectedAt이 null이다.
                    - isCartCouponAvailable: 지금 유효한 행사 쿠폰이 하나라도 있으면 true다. 보유 쿠폰은 세지 않는다.
                      false면 행사 할인이 반영되지 않은 금액이다.
                    - items: 위시리스트 조회와 같은 순서다.""")
    CombinationRecommendationsResponse getCombinationRecommendations(Long userId);

    @Operation(
            summary = "고른 상품의 금액 계산",
            description =
                    """
                    위시리스트에서 고른 상품들의 예상 결제 금액, 적용한 쿠폰, 남는 예산을 준다. 데이터를 바꾸거나 저장하지 않는다.
                    금액 계산 방법은 추천 조합 조회와 같다. 추천 조합의 items에 있는 wishlistItemId를 그대로 보내면,
                    그 사이 상품, 쿠폰, 등급이 바뀌지 않았을 때 금액, 쿠폰, expectedPrice가 추천 조합과 같다.

                    - wishlistItemIds: 필수이고 500개까지 보낸다. 빈 목록이면 0원이다.
                      같은 번호가 여러 번 있으면 한 번으로 계산하지만, 500개 제한은 보낸 개수로 센다.
                    - 고정 상품도 보내지 않으면 넣지 않는다.
                    - 예산을 넘어도 200이고 remainingBudget이 음수다. 예산을 정하지 않았으면 budget과
                      remainingBudget은 null이다.
                    - cartCoupon: 조건을 채운 행사 쿠폰과 보유 쿠폰 중 가장 많이 깎아 주는 한 장이다.
                      쓰지 않았으면 null이다. 할인액이 같으면 행사 쿠폰,
                      그다음 만료일이 가까운 보유 쿠폰을 쓴다.
                      source가 EVENT(행사 쿠폰)면 name이 null이고, OWNED(보유 쿠폰)면 collectedAt이 null이다.
                    - isCartCouponAvailable: 지금 유효한 행사 쿠폰이 하나라도 있으면 true다. 보유 쿠폰은 세지 않는다.
                      false면 행사 할인이 반영되지 않은 금액이다.
                    - items: 보낸 순서가 아니라 위시리스트 조회와 같은 순서다.

                    내 위시리스트에 없는 번호(삭제한 상품, 남의 상품 포함)가 하나라도 있으면 계산하지 않고 W001이다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.WISHLIST_ITEM_NOT_FOUND})
    CombinationPreviewResponse previewCombination(Long userId, CombinationPreviewRequest request);
}
