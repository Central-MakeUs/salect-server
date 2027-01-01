package com.salect.combination.controller;

import com.salect.combination.dto.CombinationPreviewRequest;
import com.salect.combination.dto.CombinationPreviewResponse;
import com.salect.combination.dto.CombinationRecommendationsResponse;
import com.salect.combination.dto.SampleCombinationRequest;
import com.salect.combination.dto.SampleCombinationsResponse;
import com.salect.combination.dto.SavedCombinationCreateRequest;
import com.salect.combination.dto.SavedCombinationItemsUpdateRequest;
import com.salect.combination.dto.SavedCombinationResponse;
import com.salect.combination.dto.SavedCombinationsResponse;
import com.salect.global.error.ErrorCode;
import com.salect.global.swagger.ApiErrorCodes;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;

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
                    - savedAmount: 1의 합계에서 paymentAmount를 뺀 값이다. 상품 쿠폰은 판매가에 이미 들어 있는 것으로 보고
                      아낀 금액에 넣지 않는다.
                    - gradeDiscountAmount, cartCouponDiscountAmount: savedAmount를 2의 등급 할인과 3의 주문 쿠폰으로 나눈
                      값이다. 둘을 더하면 항상 savedAmount와 같고, 없는 할인은 0이다.
                    - items의 couponPrice: 상품 쿠폰을 적용한 가격이고, 없으면 null이다. 화면의 판매가는 couponPrice이고
                      null이면 salePrice다.
                    - items의 expectedPrice: 3의 쿠폰 할인을 2까지 뺀 가격의 비율로 나눠 뺀 추가 할인 예상가다.
                      1원 미만을 버려서 남는 원은 그 가격이 가장 비싼 상품(같으면 앞 상품)에서 뺀다.
                      모두 더하면 항상 paymentAmount와 같다.
                    - cheapestSalePrice: 1의 가격(couponPrice, null이면 salePrice) 중 가장 싼 값이다.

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
                      담는다. discountRate가 null이면 0으로 본다. 같으면 등급 할인으로 많이 아낀 상품, 그다음 등급 할인까지 뺀
                      가격이 싼 상품부터다.
                      고정 상품이 없고 하나도 담지 못하면 MAX_COUNT와 같은 조합이다.
                    - MAX_COUNT(최다 구매): 상품 수가 가장 많다.
                    - VARIETY(최다 종류): 고정 상품을 모두 넣고, 고정 상품이 없는 category에서 많아야 하나씩 담아 서로 다른
                      category가 가장 많다. ETC도 하나로 센다. 예산이 남아도 더 담지 않는다.
                      수가 같으면 담은 상품의 discountRate 합이 높은 쪽, 그다음 paymentAmount가 작은 쪽이다.
                      discountRate가 null이면 0으로 본다. 그래서 예산이 넉넉하면 category마다 discountRate가 가장
                      높은 상품이고, 모자라면 category 수를 지키면서 더 싼 상품으로 바뀐다.
                      하나씩 담아서는 예산에 들지 않고 MAX_COUNT만 예산에 들면 MAX_COUNT와 같은 조합이다.
                    - MUST_BUY_ONLY: 고정 상품만 담았다. status가 MUST_BUY_OVER_BUDGET일 때만 나온다.

                    MAX_COUNT는 수가 같으면 savedAmount가 큰 쪽, 그다음 결제 금액이 작은 쪽이다.
                    고정하지 않은 상품이 20개를 넘으면 MAX_COUNT를, 상품이 많고 minAmount가 있는 쿠폰을 쓸 수 있으면
                    VARIETY도 빨리 계산하려고 근사로 골라, 더 좋은 조합이 있을 수 있다. 같은 값이면 결과는 항상 같다.
                    그래도 MAX_COUNT의 상품 수는 함께 준 다른 조합보다 적지 않다. 상품을 더 담아야 쓸 수 있는 쿠폰이 있으면
                    MAX_COUNT나 MAX_DISCOUNT의 분류 수가 VARIETY보다 많을 수 있다.
                    같은 조합이어도 3개를 모두 주고, 셋의 상품이 모두 같으면 isSameForAllKinds가 true다.

                    - cartCoupon: 3에서 쓴 쿠폰이다. 쓰지 않았으면 null이다. 할인액이 같으면 행사 쿠폰,
                      그다음 만료일이 가까운 보유 쿠폰을 쓴다.
                      source가 EVENT(행사 쿠폰)면 name이 null이고, OWNED(보유 쿠폰)면 collectedAt이 null이다.
                    - isCartCouponAvailable: 지금 유효한 행사 쿠폰이 하나라도 있으면 true다. 보유 쿠폰은 세지 않는다.
                      false면 행사 할인이 반영되지 않은 금액이다.
                    - belowLowestPriceCount: items 중 지금 판매가(salePrice)가 위시리스트의 priceComparison.lowestPrice보다
                      싼 상품 수다. 가격이 같은 상품과 lowestPrice가 null인 상품은 세지 않는다. 모든 kind에 있고,
                      없으면 0이다.
                    - itemCountAfterCouponEnds: cartCoupon이 끝난 뒤 같은 예산으로 담을 수 있는 최다 상품 수다.
                      kind가 MAX_COUNT일 때만 있고 나머지는 null이다.
                    - categoryCountAfterCouponEnds: 같은 때 VARIETY로 다시 고른 조합의 분류 수다. kind가 VARIETY일 때만 있고 나머지는 null이다.
                    - 두 값은 지금 유효한 쿠폰 중 cartCoupon의 validUntil보다 늦게 끝나는 행사 쿠폰과 보유 쿠폰만으로 다시
                      골라 센다. 아직 시작하지 않은 쿠폰은 넣지 않고, 지금 수보다 크지 않다.
                      cartCoupon이 null이거나 OWNED(보유 쿠폰)일 때, 쿠폰이 끝나면 고정 상품만 사도 예산을 넘거나 담을 수
                      있는 상품이 없을 때도 null이다.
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

    @Operation(
            summary = "예시 조합 계산",
            description =
                    """
                    로그인하지 않은 사용자가 보낸 상품으로 예시 조합과 상품별 예상가를 계산한다. 아무것도 저장하지 않는다.
                    Authorization 헤더는 보지 않는다. 만료된 토큰을 함께 보내도 되고, 결과도 달라지지 않는다.

                    - items: 필수이고 100개까지 보낸다. 빈 목록도 된다. 상품 값의 규칙은 위시리스트 담기와 같다.
                      category를 보내지 않거나 null이나 ETC로 보내면 위시리스트 담기와 같은 방법으로 채워 계산하고,
                      결과의 category에 준다. 예시 상품의 분류가 없을 때도 같다.
                      name에서 줄이 바뀐 자리의 \\n을 이어 한 줄로 만들고 잘못 읽힌 색 단어를 고치므로 결과의 name이 보낸 name과
                      다를 수 있다. requestIndex로 짝짓는다.
                      brand와 name이 같은 상품이 여러 번 있으면 하나로 보고 뒤의 값을 쓴다. name의 공백과
                      밑줄(_)은 빼고 비교한다. 뒤의 category가 ETC면 앞의 category를 남긴다. 100개 제한은 보낸 개수로 센다.
                    - 본문은 512KB까지 받는다. 이 크기나 100개를 넘으면 fieldErrors 없이 C001이다.
                    - 합친 상품이 10개보다 적으면 서버의 예시 상품을 더해 10개를 채운다. 보낸 상품과 같은 예시 상품은
                      건너뛴다. 준비된 예시 상품이 모자라면 10개보다 적을 수 있다.

                    금액 계산과 조합을 고르는 방법은 추천 조합 조회와 같다. budget은 서버가 정한 값이고, 등급 할인과
                    보유 쿠폰은 없으며 지금 유효한 행사 쿠폰만 쓴다.

                    예시 상품이 하나라도 섞이면 보낸 상품 1개를 고정 상품으로 보고 세 조합에 모두 넣는다. 그 상품
                    하나만 살 때의 paymentAmount가 budget 이하인 것 중 상품 쿠폰까지 적용한 가격이 가장 싼 상품이고,
                    같으면 먼저 보낸 상품이다. 그런 상품이 없으면 고정하지 않는다.

                    status
                    - EMPTY_WISHLIST: 보낸 상품도 예시 상품도 없다. combinations는 비어 있다.
                    - NO_AFFORDABLE_COMBINATION: 예산 안에 드는 조합이 없다. combinations는 비어 있다.
                    - RECOMMENDED: 추천했다. combinations는 MAX_DISCOUNT, MAX_COUNT, VARIETY 순서로 항상 3개다.
                    추천 조합의 나머지 status와 kind는 나오지 않는다.

                    combinations의 items
                    - 보낸 상품이 보낸 순서대로 먼저 오고, 예시 상품이 그 뒤에 온다. 같은 상품을 여러 번 보냈으면
                      처음 보낸 자리에 온다.
                    - requestIndex: 보낸 items에서 몇 번째 상품인지다(0부터). 같은 상품을 여러 번 보냈으면 마지막 것의
                      번호라서 오름차순이 아닐 수 있다. 예시 상품이면 null이고 isSample이 true다.""")
    @SecurityRequirements
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE})
    SampleCombinationsResponse calculateSampleCombinations(SampleCombinationRequest request);

    @Operation(
            summary = "조합 저장",
            description =
                    """
                    추천 조합이나 직접 고른 조합을 저장하고, 저장한 조합을 준다. 최대 10개까지 저장한다.

                    - kind: 필수. 추천 조합을 저장하면 그 조합의 kind를 그대로, 직접 고른 조합이면 CUSTOM을 보낸다.
                      상품이 그 kind의 추천 결과인지는 확인하지 않는다.
                    - wishlistItemIds: 필수이고 1~500개를 보낸다. 같은 번호가 여러 번 있으면 하나로 저장하지만,
                      500개 제한은 보낸 개수로 센다.
                    - 예산은 받지 않고 서버에 저장된 지금 예산을 함께 저장한다. 나중에 예산을 바꿔도 저장한 조합의
                      budget은 그대로다.

                    응답의 cheaperCombination은 항상 null이다. 저장한 조합 조회에서만 계산한다.

                    kind와 상품이 모두 같은 조합이 이미 있으면 새로 만들지 않고, 그 조합의 예산과 저장 시각을 지금 값으로
                    바꿔 200으로 준다. 이때는 10개가 있어도 된다. 새로 저장했으면 201이다.

                    내 위시리스트에 없는 번호(삭제한 상품, 남의 상품 포함)가 하나라도 있으면 저장하지 않고 W001이다.
                    10개가 있는데 새 조합을 저장하면 B002다.""")
    @ApiResponse(responseCode = "201", description = "새로 저장함", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "200",
            description = "같은 조합이 이미 있어 예산과 저장 시각만 바꿈",
            useReturnTypeSchema = true)
    @ApiErrorCodes({
        ErrorCode.INVALID_INPUT_VALUE,
        ErrorCode.WISHLIST_ITEM_NOT_FOUND,
        ErrorCode.SAVED_COMBINATION_LIMIT_EXCEEDED
    })
    ResponseEntity<SavedCombinationResponse> saveCombination(
            Long userId, SavedCombinationCreateRequest request);

    @Operation(
            summary = "저장한 조합 조회",
            description =
                    """
                    저장한 조합을 상품까지 모두 준다. 최근에 저장한 순이고 페이지를 나누지 않는다. 조합 하나만 주는 API는
                    따로 없으므로 목록에서 id로 찾는다. 없으면 지워진 조합이다.

                    금액은 저장할 때의 값이 아니라 지금 가격, 쿠폰, 등급으로 부를 때마다 다시 계산한다. 계산 방법은
                    추천 조합 조회와 같다.

                    - budget: 저장할 때의 예산이다. remainingBudget은 여기서 paymentAmount를 뺀 값이라 예산을 넘으면
                      음수다. 예산을 정하지 않고 저장했으면 둘 다 null이다.
                    - isItemRemoved: 저장한 뒤 위시리스트에서 지워 빠진 상품이 있으면 true다. 상품을 바꾸거나 같은 조합을
                      다시 저장하면 false로 돌아간다. 상품이 모두 지워진 조합은 목록에 나오지 않고 개수에도 세지 않는다.
                    - items: 위시리스트 조회와 같은 순서다.
                    - cheaperCombination: 저장한 조합보다 싸게 살 수 있는 같은 kind의 새 추천 조합이다. 회원의 지금 예산이
                      아니라 저장한 조합의 budget으로, 지금 위시리스트, 쿠폰, 등급을 써서 추천 조합 조회와 같은 방법으로 고른다.
                      필드의 뜻은 저장한 조합의 같은 이름과 같고, remainingBudget도 저장한 조합의 budget에서 뺀 값이다.
                      다음을 모두 만족할 때만 준다.
                      1) 저장한 조합에 남은 상품의 expectedPrice가 하나라도 저장하거나 상품을 바꿀 때와 다르다. 상품 가격,
                      적용되는 쿠폰, 등급이 바뀌면 달라진다. 새 상품을 담거나, 이 조합에 적용되지 않는 쿠폰이 시작한 것만으로는
                      주지 않는다. 상품을 지워 남은 상품이 나눠 받는 쿠폰 할인액이 달라져도 바뀐 것으로 본다.
                      2) paymentAmount가 저장한 조합보다 5,000원 이상이거나 저장한 조합의 paymentAmount의 3% 이상
                      작다. 3%는 반올림하지 않고 비교한다.
                      3) MAX_DISCOUNT와 MAX_COUNT면 상품 수가, VARIETY면 분류 수가 저장한 조합에 남은 상품보다 적지 않다.
                      kind가 CUSTOM이나 MUST_BUY_ONLY일 때, budget이 null일 때, 그 budget으로 다시 추천한 status가
                      RECOMMENDED가 아닐 때도 null이다.
                      이 조합으로 바꾸려면 저장한 조합의 상품 바꾸기에 isCheaperCombination을 true로 보낸다.""")
    SavedCombinationsResponse getSavedCombinations(Long userId);

    @Operation(
            summary = "저장한 조합의 상품 바꾸기",
            description =
                    """
                    보낸 상품으로 조합 전체를 바꾸고 바뀐 조합을 준다. 빼지 않을 상품도 함께 보낸다.
                    wishlistItemIds의 기준은 조합 저장과 같다.

                    저장 시각은 항상 지금 시각으로 바뀐다. kind와 예산은 isCheaperCombination에 따라 다르다.
                    - false(보내지 않거나 null이어도 같다): 지금 상품과 다르면 kind가 CUSTOM이 되고, 같으면 그대로다.
                      예산은 어느 쪽이든 지금 예산으로 바뀐다.
                    - true: 저장한 조합 조회의 cheaperCombination에 있는 상품으로 바꿀 때 보낸다. 상품이 달라도 kind와
                      저장할 때의 budget이 그대로다. 보낸 상품이 추천 결과인지는 확인하지 않는다.

                    응답의 cheaperCombination은 항상 null이다. 필요하면 저장한 조합을 다시 조회한다.

                    없는 조합, 남의 조합, 상품이 모두 지워진 조합은 똑같이 B001이다. 내 위시리스트에 없는 번호가
                    하나라도 있으면 바꾸지 않고 W001이다.""")
    @ApiErrorCodes({
        ErrorCode.INVALID_INPUT_VALUE,
        ErrorCode.SAVED_COMBINATION_NOT_FOUND,
        ErrorCode.WISHLIST_ITEM_NOT_FOUND
    })
    SavedCombinationResponse changeSavedCombinationItems(
            Long userId, Long combinationId, SavedCombinationItemsUpdateRequest request);

    @Operation(
            summary = "저장한 조합 삭제",
            description = "이미 없는 조합이나 남의 조합이어도 204를 주고, 남의 조합은 지우지 않는다. 위시리스트의 상품은 그대로 남는다.")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE})
    void deleteSavedCombination(Long userId, Long combinationId);
}
