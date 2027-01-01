package com.salect.wishlist.controller;

import com.salect.global.error.ErrorCode;
import com.salect.global.swagger.ApiErrorCodes;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResponse;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistPriceConfirmRequest;
import com.salect.wishlist.dto.WishlistPriceRecordsResponse;
import com.salect.wishlist.dto.WishlistResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;

/** 위시리스트 API 문서. */
@Tag(name = "Wishlist", description = "위시리스트")
public interface WishlistApiDocs {

    @Operation(
            summary = "위시리스트에 담기",
            description =
                    """
                    캡처에서 읽은 상품을 1~200개 담고, 요청한 순서대로 결과를 준다. 하나라도 틀리면 전부 담지 않는다.
                    브랜드와 상품명이 같으면 같은 상품이다. 상품명의 공백과 밑줄(_)은 빼고 비교하고, 먼저 등록된 상품의
                    표기를 쓴다. 다만 등록된 표기에서는 색을 알 수 없고 보낸 표기에서는 알 수 있으면(팬츠블랙, 팬츠_블랙) 보낸
                    표기로 바꾼다. 줄이 바뀐 자리를 보고 서버가 색으로 짐작해 띄운 이름으로는 바꾸지 않는다.
                    상품명의 색이 다르면 다른 상품으로 담는다.
                    화면에서 상품명의 줄이 바뀐 자리에는 \\n을 넣어 보낸다. 서버가 붙일지 띄울지 정해 한 줄로 잇는다.
                    캡처에서 자주 잘못 읽히는 색 단어는 서버가 고쳐 담는다. 그래서 결과의 name이 보낸 name과 다를 수 있다.

                    salePrice에는 상품 목록에 보이는 할인가를 보낸다. 쿠폰이 이미 적용된 가격이어도 그대로 보내고,
                    원가, 카드 할인가, 쿠폰 할인액은 보내지 않는다.

                    - ADDED: 새로 담았다. 더 나중에 본 가격이 있으면 item의 가격은 보낸 가격과 다를 수 있다.
                    - ALREADY_IN: 이미 담겨 있다. capturedAt이 지금 가격보다 나중일 때만 가격과 분류를 바꾸고,
                      판매가가 바뀌었으면 previousSalePrice에 이전 판매가를 준다. 이번 요청에서 새로 담은
                      상품이 같은 요청에 또 있으면 null이다. 다른 회원이나 운영진이 본 가격으로 이미
                      바뀐 상품이면 그 가격이 지금 가격이다. (위시리스트 조회 설명 참고) 이때 분류는 내가 전에
                      보낸 캡처보다 나중에 찍었으면 바꾼다.

                    화면에서 이름 끝이 "..."으로 잘렸으면 읽은 이름을 "..."까지 그대로 name에 보낸다. 끝이 점 두 개 이상이거나
                    말줄임표(…, ⋯)면 잘린 이름이고, 끝을 "..."으로 맞춰 저장한다. 결과가 요청 순서인 것은 같다.
                    - 브랜드가 같고 이름이 "..." 앞부분으로 시작하는 상품이 서버에 하나뿐이면 그 상품으로 담고 전체 이름을 준다.
                      이때도 공백과 밑줄은 빼고 비교한다.
                      없거나 여럿이거나, 한 화면에 같은 잘린 이름이 둘 이상이면 잘린 이름 그대로 담는다.
                    - 잘린 이름으로 담은 뒤 전체 이름을 캡처하면, 맞는 상품이 하나일 때 새로 담지 않고 그 상품의 이름을 채운다.
                      (ALREADY_IN)
                    - capturedAt이 같은 상품은 한 화면에서 찍은 것으로 본다. 한 화면의 상품에는 모두 그 화면을 찍은 시각을 보낸다.
                      capturedAt이 없는 상품은 모두 한 화면으로 보므로, 겹쳐 찍은 화면의 같은 상품이 두 번 담길 수 있다.
                    - 이미 담긴 상품과는 내가 마지막으로 본 가격으로 짝짓는다. 다른 회원이나 운영진이 본 가격으로 바뀐 뒤에
                      찍은 화면이면 바뀐 가격과도 견준다. 이름과 판매가가 같으면 같은 상품이고, 판매가가 바뀐 상품이 분명하면
                      가격을 바꾼다. 담긴 가격과 10분 안에 찍은 화면인데 판매가가 다르면 다른 상품으로 보고 새로 담는다. 어느 상품인지 모르면 가격을 바꾸지 않고 ALREADY_IN과 함께 후보 상품 하나를 item에 주며,
                      previousSalePrice와 results[].priceCheck는 null이다.
                      판매가가 같은데 couponPrice를 보내지 않으면 저장된 couponPrice를 그대로 둔다.

                    category를 보내지 않거나 null이나 ETC로 보내면 서버가 분류를 채워 item.category에 준다.
                    - 같은 상품에서 앱이 가장 많이 읽은 분류, 상품명과 브랜드로 찾은 분류 순서로 쓰고, 찾지 못하면 ETC다.
                    - 채운 분류는 다시 캡처할 때 읽은 분류로 바뀐다. 이번에도 읽지 못했거나, 잘린 이름으로 담은 상품의
                      전체 이름을 알게 되면 다시 채운다. 앱이 읽은 분류는 읽지 못한 캡처로 바뀌지 않는다.
                    - 사용자가 PATCH로 바꾼 분류는 다시 캡처해도 바뀌지 않는다.

                    capturedAt은 2020-01-01T00:00:00Z부터 받는다.
                    찍은 날짜를 모르면 capturedAt을 보내지 않거나 null로 보낸다. 서버 시각에 캡처한 것으로 보고 담는다.
                    캡처를 편집한 흔적이 있으면 isEdited를 true로 보낸다. 보내지 않거나 null이면 false다.
                    상품명이나 가격을 사용자가 직접 입력했으면 isManualInput을 true로 보낸다.
                    item의 priceComparison, gradeDiscountAmount, expectedPrice, priceCheck, colorName, priceChange의 뜻은
                    위시리스트 조회와 같다.
                    한 요청에 같은 상품이 또 있으면 각 결과의 salePrice와 couponPrice로 계산한다.

                    다음 캡처의 가격은 내 위시리스트에만 담고, 모두가 함께 쓰는 가격 기록에는 넣지 않는다. 응답 형식은 같다.
                    - 서버가 요청을 받은 때를 기준으로 찍은 지 7일이 넘었다. (정확히 7일이면 넣는다)
                    - capturedAt이 없거나 null이다.
                    - isEdited가 true다.
                    - 이름이 "..."으로 잘렸다. 전체 이름의 상품으로 담겼어도 넣지 않는다.

                    priceCheck는 결과(results[].priceCheck)와 상품(results[].item.priceCheck)에 하나씩 있고 뜻이 다르다.
                    담은 직후 물어볼지는 results[].priceCheck로 정한다. 아래 설명의 priceCheck는 모두 이것이다.
                    - results[].priceCheck: 이번에 보낸 캡처의 가격을 사용자에게 물어볼지.
                    - results[].item.priceCheck: 이 상품의 지금 가격이 사용자의 확인을 기다리는지. 위시리스트 조회의
                      priceCheck와 같은 값이다.
                    - 확인을 기다리는 상품에 더 오래된 캡처를 보내면 results[].priceCheck는 null이고 item.priceCheck는 있다.
                    - 한 요청에 같은 상품이 또 있어 가격이 뒤에서 바뀌었으면, 앞 결과는 둘 다 null이다.
                    - 둘 다 있어도 usualPrice는 다를 수 있다. results[].priceCheck는 이번 요청의 가격을 기록하기 전,
                      item.priceCheck는 기록한 뒤의 보통 가격이다.

                    priceCheck가 null이 아니면 캡처한 가격(item.salePrice)이 맞는지 사용자에게 물어본다.
                    보통 가격(priceCheck.usualPrice, 최근 180일 가격 기록의 중간값)의 절반 이하이거나 2배 이상일 때다.
                    [맞아요]로 들어온 가격은, 캡처한 날짜가 다른 비슷한 가격(높은 쪽의 10% 이내)이 하나 더 [맞아요]로
                    들어온 뒤부터 보통 가격에 반영된다.
                    이때도 상품은 캡처한 가격으로 이미 담겨 있다.

                    - [맞아요]: POST /api/v1/wishlist-items/{itemId}/price-confirmation 에 화면에서 본
                      item.salePrice를 보낸다.
                      캡처한 가격이 모두가 함께 쓰는 가격 기록에 들어간다. 위의 가격 기록에 넣지 않는 캡처면
                      확인만 끝나고 기록에는 들어가지 않는다.
                    - [수정하기]: PATCH /api/v1/wishlist-items/{itemId} 로 고친 salePrice를 보낸다.
                      내 위시리스트만 바뀌고, 캡처한 가격도 고친 가격도 가격 기록에 들어가지 않는다.
                    - 아무것도 하지 않음: 캡처한 가격으로 담긴 채 남고, 가격 기록에는 들어가지 않는다.

                    같은 가격을 나나 다른 회원이 전에 확인했어도, 보통 가격과 여전히 크게 다르면 새로 캡처할 때마다 다시 물어본다.
                    응답을 받지 못해 같은 요청을 다시 보내면, 아직 확인하거나 고치지 않은 상품은 priceCheck를 다시 준다.
                    capturedAt이 서버 시각보다 미래면 서버 시각에 캡처한 것으로 본다. 그래서 기기 시계가 빠르거나 capturedAt이 없으면
                    같은 요청을 다시 보내도 새 캡처로 처리되어, 이미 확인하거나 고친 가격도 다시 물을 수 있다.

                    priceCheck는 다음 경우 null이다.
                    - 보통 가격과 크게 다르지 않거나, 견줄 최근 180일 가격 기록이 없다.
                    - isManualInput이 true다.
                    - 이 캡처가 상품의 지금 가격이 아니다. 더 나중 가격이 이미 있거나, 한 요청에 같은 상품이 또 있어 가격이 바뀐 때다.
                    - 이미 확인하거나 고친 캡처를 다시 보냈다. (capturedAt이 미래이거나 없던 캡처는 위처럼
                      다시 물을 수 있다)""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.WISHLIST_LIMIT_EXCEEDED})
    WishlistAddResponse add(Long userId, WishlistAddRequest request);

    @Operation(
            summary = "위시리스트 조회",
            description =
                    """
                    고정 상품을 먼저, 그다음 최근에 담은 순으로 전부 준다. 회원이 이름을 고쳤으면 name은 고친 이름이다.

                    같은 상품을 다른 회원이 더 나중에 캡처했거나 운영진이 등록했으면 salePrice가 그 가격으로 바뀐다. 이때
                    couponPrice는 null이 되고, 조합 API도 바뀐 가격으로 계산한다. 회원이 직접 입력하거나 고친 가격은
                    바뀌지 않고, 다시 캡처하면 그때부터 다시 바뀐다. 가격 기록에 넣지 않는 캡처(위시리스트에 담기 설명
                    참고)와 색만 다른 상품의 가격으로는 바뀌지 않는다. [맞아요]로 확인한 가격은 날짜가 다른 비슷한 가격이
                    하나 더 [맞아요]로 들어왔을 때만 다른 회원의 가격을 바꾼다.

                    priceChange는 담았을 때와 달라진 가격이다. 보여 줄 변화가 없으면 null이다.

                    - addedPrice: 담았을 때 판매가. 직접 입력해 담았으면 처음 캡처한 판매가다.
                      priceCheck를 받은 가격으로 담았으면 잘못 읽었을 수 있어, 담을 때 서버가 알고 있던 이 상품의 최근 판매가다.
                      그 가격을 [맞아요]로 확인하면 확인한 판매가로 바뀐다. 담을 때 최근 판매가를 몰랐으면 조회만 해서는
                      정해지지 않고(priceChange는 null), 다음에 담거나 수정하거나 [맞아요]로 확인할 때, 확인을 기다리지
                      않는 판매가로 정해진다.
                    - changeAmount: salePrice - addedPrice. 내렸으면 음수, 올랐으면 양수다.
                    - changedAt: 지금 판매가로 바뀐 시각. 같은 가격이 다시 캡처돼도 그대로다.
                    - null인 경우: 담았을 때와 판매가가 같다, 바뀐 지 7일이 넘었다(정확히 7일이면 준다), 직접 입력하거나 고친
                      가격이다, priceCheck를 기다린다, 직접 입력해 담고 아직 캡처하지 않았다.
                    - 홈에는 priceChange가 null이 아닌 상품을 고정 상품 먼저, 그다음 changedAt이 최근인 순으로 필요한 만큼
                      잘라서 보여 준다.

                    priceComparison은 지금 판매가(salePrice)를 최근 180일의 가격 기록과 비교한 값이고 항상 있다.
                    브랜드와 색을 뺀 상품명이 같은 상품의 기록을 합쳐서 쓴다.

                    - reliability: INSUFFICIENT는 기록이 1건 이하, SUFFICIENT는 서로 다른 날짜 3일 이상이고
                      첫 기록과 마지막 기록이 14일 이상 떨어짐, OBSERVED는 그 사이다.
                    - lowestPrice, lowestRecordedOn: 지금 가격과 같은 기록을 뺀 나머지의 최저가와 그 날짜(한국, yyyy-MM-dd).
                      같은 가격이면 최근 날짜다.
                    - discountRate: (최저가 - 지금 판매가) / 최저가의 퍼센트를 반올림한 정수.
                      양수면 최저가보다 낮고, 음수면 비싸고, 반올림해서 0이면 거의 같다.
                    - INSUFFICIENT면 lowestPrice, lowestRecordedOn, discountRate는 모두 null이다.

                    priceCheck는 이 상품의 지금 가격(salePrice)이 사용자의 확인을 기다릴 때만 있고, 아니면 null이다.
                    담을 때 보통 가격과 크게 달라 물어봤지만 아직 [맞아요]나 [수정하기]를 하지 않은 상품이다.

                    - usualPrice: 보통 가격. 조회할 때마다 최근 180일 가격 기록의 중간값으로 다시 구하므로 담을 때와 다를 수 있다.
                    - 가격을 확인하거나 고치거나, 다른 회원이나 운영진이 더 나중에 본 가격으로 바뀌면 null이 된다. 이름, 메모, 고정만 고치면 그대로다.
                    - 확인을 기다려도 견줄 최근 180일 기록이 없어졌으면 null이다.
                    - 담기 응답의 results[].priceCheck(이번에 보낸 캡처를 물어볼지)와는 뜻이 다르다.

                    colorName은 캡처한 상품명에 적힌 색이다. 여러 색을 묶은 상품은 "5 COLOR"처럼 적힌 그대로고, 색이 없으면
                    null이다. "..."으로 잘린 이름의 마지막 낱말은 색으로 보지 않는다. 회원이 이름을 고쳐도 캡처한 상품명의 색을 준다. 가격 기록 조회의 colorName과 같은 규칙이다.

                    gradeDiscountAmount와 expectedPrice는 내 무신사 등급으로 계산한 값(원)이고 항상 있다.
                    등급을 바꾸면 다음 조회부터 바뀐다.

                    - gradeDiscountAmount: 등급 할인액. couponPrice와 salePrice 중 작은 값에 등급 할인율을 곱하고
                      1원 미만은 버린다. 등급을 정하지 않았거나 할인율이 0%면 0이다.
                    - expectedPrice: 추가 할인 예상가. couponPrice와 salePrice 중 작은 값에서 gradeDiscountAmount를 뺀다.
                      couponPrice가 없으면 salePrice에서 뺀다.
                    - 주문 쿠폰(행사 쿠폰과 보유 쿠폰)은 넣지 않는다. 조합 API의 expectedPrice는 주문 쿠폰 할인의
                      몫까지 뺀 값이라 같은 상품이라도 다를 수 있다.""")
    WishlistResponse getItems(Long userId);

    @Operation(
            summary = "위시리스트 상품의 가격 기록 조회",
            description =
                    """
                    최근 180일의 가격 기록과, 지금 판매가를 그 기록과 비교한 값, 더 쓸 수 있는 주문 쿠폰을 준다. 날짜는 모두 한국 날짜(yyyy-MM-dd)다.
                    브랜드와 색을 뺀 상품명이 같은 상품의 기록을 합치고, 날짜와 판매가가 같으면 한 건으로 본다.
                    reliability, lowestPrice, lowestRecordedOn, discountRate는 목록의 priceComparison과 같은 값이다.

                    - discountRate: 양수면 최저가보다 낮고, 음수면 비싸다.
                    - priceLevel: 지금 판매가가 보통 가격(최근 180일 가격 기록의 중간값)에 견줘 어느 편인지. 위에서부터 먼저 맞는 것을 준다.
                      - null: reliability가 SUFFICIENT가 아니다.
                      - CHEAP(저렴한 편): lowestPrice보다 싸다.
                      - null: 보통 가격이 없다. 기록이 모두 회원이 확인한 가격이고, 그중 날짜가 다른 비슷한 가격(10% 이내)이 없을 때다.
                      - CHEAP: 보통 가격의 90% 이하다.
                      - EXPENSIVE(비싼 편): 보통 가격의 110% 이상이다.
                      - AVERAGE(평이한 편): 나머지.
                    - 직접 입력한 가격과 회원의 확인을 기다리는 가격에도 discountRate와 priceLevel이 나온다.
                      확인을 기다리는 동안 숨기려면 위시리스트 조회의 priceCheck가 null이 아닌지 본다.
                    - lowestPrice, highestPrice와 그 날짜·색: 비교용 값이다. 지금 가격과 날짜와 판매가가 같은 기록을 빼고 고른다.
                      "최저가보다 N% 낮아요"처럼 지금 가격을 이전 기록과 견줄 때 쓴다.
                    - priceRange: 지금 판매가까지 넣은 최저가와 최고가다. 가격 막대의 양 끝에 쓴다.
                      지금 가격이 가장 싸면 priceRange.lowestPrice는 지금 가격이고, 바깥의 lowestPrice는 이전 기록의 최저가다.
                      예: 지금 40,000원이고 이전 기록이 50,000원과 60,000원이면 lowestPrice는 50000, discountRate는 20,
                      priceRange는 40000~60000이다.
                      색은 그 가격의 기록 중 가장 최근 것의 색이고, 그 가격의 기록이 없으면 내 상품의 색이다.
                    - INSUFFICIENT면 lowest로 시작하는 값, highest로 시작하는 값, discountRate, priceLevel, priceRange는 모두 null이고
                      records는 0~1건이다.
                    - lowestColorName, highestColorName(priceRange 안의 값도), records의 colorName: 상품명에 적힌 색이다.
                      여러 색을 묶은 상품은 "5 COLOR"처럼 적힌 그대로고, 색이 없으면 null이다.
                    - isOtherColorIncluded: records에 내 상품과 색 이름이 다른 기록이 있으면 true다.
                    - records: 최근 날짜부터, 같은 날은 낮은 가격부터 준다.
                      - changeAmount: 바로 전 기록(다음 순서)보다 오른 금액. 내렸으면 음수고, 가장 오래된 기록은 null이다.
                      - isAddedDay: 상품을 담은 날의 기록. 그날 기록이 여럿이면 지금 판매가와 같은 기록만 true다.
                        지금 판매가가 다른 회원이나 운영진이 본 가격으로 바뀐 것이면 담았을 때 가격과 같은 기록을 찾는다.
                        처음 담은 가격이 가격 기록에 들어가지 않았으면(직접 입력했거나, 가격 기록에 넣지 않는
                        캡처거나, priceCheck를 받고 확인하지 않음)
                        날짜와 판매가가 처음 담은 가격과 같은 기록만 true고, 가격을 고치거나 다시 캡처한 뒤에는 모두 false다.
                        priceCheck를 받은 가격으로 담고 확인하지 않은 채 다른 회원이나 운영진이 본 가격으로 바뀌었으면, 담은 날의
                        기록 중 판매가가 priceChange의 addedPrice 기준과 같은 다른 회원의 기록이 true일 수 있다.
                      - isLowest, isHighest: records 전체에서 가장 싼 기록과 가장 비싼 기록 하나씩만 true다.
                        지금 가격의 기록도 넣어 고르므로 lowestRecordedOn, highestRecordedOn의 기록과 다를 수 있다.
                        같은 가격이면 가장 최근 기록이고, INSUFFICIENT면 모두 false다.
                        지금 가격이 records에 없으면(직접 입력했거나 확인을 기다리는 가격 등) priceRange에만 들어간다.
                    - cartCoupon: "5만 원 이상 사면 10% 쿠폰을 더 쓸 수 있어요"처럼 안내할 주문 쿠폰 1장이다. 문장은 앱이 만든다.
                      지금 유효한 행사 쿠폰과 만료되지 않은 보유 쿠폰 중 할인액이 가장 큰 것을 준다.
                      - 할인액은 이 상품의 추가 할인 예상가(위시리스트 조회의 expectedPrice)와 쿠폰의 minAmount 중 큰 금액을
                        주문한다고 보고, 최대 할인액까지 적용해 비교한다. 같으면 행사 쿠폰, 그다음 만료일이 가까운 보유 쿠폰이다.
                      - minAmount, minCount는 쿠폰을 쓸 수 있는 조건이다. 이 상품만으로는 채우지 못할 수도 있다.
                        minCount는 쿠폰을 고를 때 보지 않는다.
                      - 안내할 쿠폰이 없으면 null이다. 이때는 쿠폰 문구를 숨긴다.
                      - expectedPrice에는 이 쿠폰의 할인을 넣지 않는다.
                      - 상품 가격이나 회원 등급을 바꾸면 쿠폰이 달라질 수 있으므로 이 API를 다시 조회한다.

                    없는 상품과 남의 상품은 똑같이 W001이다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.WISHLIST_ITEM_NOT_FOUND})
    WishlistPriceRecordsResponse getPriceRecords(Long userId, Long itemId);

    @Operation(
            summary = "위시리스트 상품 수정",
            description =
                    """
                    보낸 값만 바꾸고 바뀐 상품을 준다. 고친 이름과 가격은 본인에게만 보인다.
                    고친 salePrice는 다른 회원이나 운영진의 가격으로 바뀌지 않고, priceChange는 null이다. 다시 캡처하면 그때부터
                    다시 바뀐다.
                    salePrice를 고치면 couponPrice는 비우고, gradeDiscountAmount와 expectedPrice는 새 salePrice로 계산한다.
                    담을 때 priceCheck를 받은 상품은 salePrice를 다른 값으로 고치면 더 확인하지 않아도 된다.
                    지금과 같은 salePrice를 보내면 고친 것으로 보지 않는다.
                    응답의 priceCheck는 salePrice를 고쳤으면 null이고, 다른 값만 고쳤으면 그대로다. 뜻은 위시리스트 조회와 같다.
                    optionText는 빈 문자열을 보내면 지운다.
                    category를 보내면 다시 캡처해도 그 분류가 바뀌지 않는다. ETC로도 바꿀 수 있고, 지금과 다른 분류로 바꾸면
                    subCategory는 비운다. 보내지 않거나 null이면 그대로 둔다.
                    없는 상품과 남의 상품은 똑같이 W001이다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.WISHLIST_ITEM_NOT_FOUND})
    WishlistItemResponse update(Long userId, Long itemId, WishlistUpdateRequest request);

    @Operation(
            summary = "캡처한 가격이 맞다고 확인",
            description =
                    """
                    담기 응답의 results[].priceCheck나 위시리스트 조회의 priceCheck가 있는 상품에서 [맞아요]를 누르면 부른다.
                    itemId는 그 상품의 id이고, salePrice에는 화면에서 본 그 상품의 salePrice를 그대로 보낸다. (필수, 1~100000000)
                    캡처한 판매가와 쿠폰가를 캡처한 날짜의 가격 기록에 넣고 상품을 준다. 이때부터 다른 회원의 가격 비교에도 쓰인다.
                    다른 회원의 위시리스트 가격은 날짜가 다른 비슷한 가격(10% 이내)이 하나 더 [맞아요]로 들어왔을 때만 바꾼다.
                    담을 때 가격 기록에 넣지 않는 캡처였으면(위시리스트에 담기 설명 참고) 확인만 끝내고 기록하지 않는다.
                    7일이 지났는지는 담을 때 정해지므로, 며칠 뒤에 확인해도 달라지지 않는다.
                    가격 기록에 누가 확인했는지는 남기지 않는다.

                    확인을 기다리는 상품이 아니면(이미 확인했거나 가격을 고쳤거나, 다른 회원이 더 나중에 본 가격으로 바뀐 상품 포함) 아무것도 바꾸지 않고 200으로 상품을 준다.
                    그래서 두 번 누르거나 다시 보내도 된다.
                    보낸 salePrice가 지금 확인을 기다리는 판매가와 다르면(그 사이 다른 기기에서 다시 캡처한 때 등) 기록하지 않고,
                    확인도 계속 기다리며, 지금 상품을 200으로 준다. 응답의 salePrice가 보낸 값과 다르면 그 상품으로 화면을
                    바꾸고, 응답의 salePrice로 자동으로 다시 부르지 않는다. 사용자가 보지 않은 가격이 기록에 들어갈 수 있다.
                    응답의 priceCheck는 확인됐으면 null이고, 계속 기다리면 그대로 있다. 뜻은 위시리스트 조회와 같다.
                    없는 상품과 남의 상품은 똑같이 W001이다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.WISHLIST_ITEM_NOT_FOUND})
    WishlistItemResponse confirmPrice(
            Long userId, Long itemId, WishlistPriceConfirmRequest request);

    @Operation(
            summary = "위시리스트 상품 삭제",
            description = "한 번에 500개까지 지운다. 없는 상품과 남의 상품은 건너뛰고 204를 준다. 예: ids=1,2,3")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE})
    void delete(Long userId, List<Long> ids);
}
