package com.salect.purchase.controller;

import com.salect.global.error.ErrorCode;
import com.salect.global.swagger.ApiErrorCodes;
import com.salect.purchase.dto.PurchaseCreateRequest;
import com.salect.purchase.dto.PurchaseResponse;
import com.salect.purchase.dto.PurchaseUpdateRequest;
import com.salect.purchase.dto.PurchasesResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;

/** 구매 기록 API 문서. */
@Tag(name = "Purchase", description = "구매 기록")
public interface PurchaseApiDocs {

    @Operation(
            summary = "구매하러 간 조합 기록",
            description =
                    """
                    [구매하러 가기]를 누를 때 부른다. 그 조합을 지금 값으로 남기고, 남긴 기록을 준다.
                    저장하지 않은 추천 조합이나 직접 고른 조합도 된다. 위시리스트와 저장한 조합은 바뀌지 않는다.

                    - kind, wishlistItemIds: 기준이 조합 저장과 같다. 추천 조합과 저장한 조합은 그 조합의 kind를 그대로,
                      직접 고른 조합이면 CUSTOM을 보낸다.
                    - 금액과 예산은 받지 않고 서버가 지금 값으로 계산한다. 계산 방법은 추천 조합 조회와 같다. 화면을 연 뒤
                      상품, 쿠폰, 등급이 바뀌었으면 화면에 보인 금액과 다를 수 있다.
                    - 나중에 가격, 이름, 쿠폰, 예산이 바뀌거나 위시리스트에서 상품을 지워도 기록의 값은 그대로다.

                    새로 기록했으면 201이다. kind와 상품이 모두 같은, 아직 답하지 않은 기록이 있으면 새로 만들지 않고
                    그 기록의 시각, 금액, 예산을 지금 값으로 바꿔 200으로 준다. 이때 isPromptHidden은 false로 돌아가 다시 묻는다.
                    답하지 않은 기록은 최근 20개까지만 남고, 넘으면 오래된 것부터 지워진다.

                    내 위시리스트에 없는 번호(삭제한 상품, 남의 상품 포함)가 하나라도 있으면 기록하지 않고 W001이다.""")
    @ApiResponse(responseCode = "201", description = "새로 기록함", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "200",
            description = "답하지 않은 같은 기록이 있어 지금 값으로 바꿈",
            useReturnTypeSchema = true)
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.WISHLIST_ITEM_NOT_FOUND})
    ResponseEntity<PurchaseResponse> createPurchase(Long userId, PurchaseCreateRequest request);

    @Operation(
            summary = "답하지 않은 구매 기록 조회",
            description =
                    """
                    "조합대로 샀나요?"에 아직 답하지 않은 기록을 최근에 간 순으로 모두 준다. 답한 기록은 나오지 않는다.
                    회원이 앱으로 돌아왔을 때 부르고, isPromptHidden이 false인 첫 번째 기록으로 팝업을 띄운다.
                    그런 기록이 없으면 띄우지 않는다.

                    - isPromptHidden이 true인 기록도 답하지 않았으면 목록에 있다.
                    - 금액, 예산, 상품은 구매하러 갈 때의 값이다. 그 뒤 위시리스트에서 지운 상품은 wishlistItemId만 null이다.""")
    PurchasesResponse getUnansweredPurchases(Long userId);

    @Operation(
            summary = "구매 기록에 답하기, 다시 보지 않기",
            description =
                    """
                    answer나 isPromptHidden 중 하나만 보낸다. 둘 다 없거나 둘 다 있으면 C001이다. 바뀐 기록을 준다.

                    팝업에서 누른 버튼마다 이렇게 처리한다.
                    - [샀어요]: answer를 AS_PLANNED로 보낸다.
                    - [다르게 샀어요]: answer를 DIFFERENT로 보낸다.
                    - [아직이에요]나 X: 아무것도 보내지 않는다. "다시 보지 않기"를 켰을 때만 isPromptHidden을 true로 보낸다.
                      답하지 않은 기록으로 남고 팝업만 뜨지 않는다. false는 보낼 수 없다.

                    처음 답하면(두 답 모두)
                    - 예산이 끝나 내 정보의 budget과 budgetUpdatedAt이 null이 된다. 이 응답의 budget은 구매하러 갈 때의
                      예산이라 그대로다. 내 정보의 budget이 null이면 예산을 정하기 전 상태로 보여 준다. 추천 조합 조회의
                      status도 BUDGET_REQUIRED가 된다.
                    - 답하지 않은 다른 기록의 isPromptHidden이 모두 true로 바뀐다. 앱이 목록을 가지고 있으면 다시 조회한다.
                    - 위시리스트와 저장한 조합은 바뀌지 않는다.

                    구매하러 간 뒤에 다른 기록에 답해 그때의 예산이 이미 끝났으면, 처음 답해도 answer와 answeredAt만 저장한다.
                    그 뒤 새로 정한 예산과 다른 기록은 그대로다. 그래서 답한 뒤에는 budget을 바로 비우지 말고 내 정보를 다시
                    조회해 맞춘다.

                    이미 답한 기록에 다시 보내면 answer만 바뀐다. answeredAt, 예산, 다른 기록은 그대로라 재시도해도 된다.

                    없는 기록과 남의 기록은 똑같이 G001이다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.PURCHASE_NOT_FOUND})
    PurchaseResponse updatePurchase(Long userId, Long purchaseId, PurchaseUpdateRequest request);
}
