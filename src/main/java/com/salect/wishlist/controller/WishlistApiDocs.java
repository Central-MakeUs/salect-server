package com.salect.wishlist.controller;

import com.salect.global.error.ErrorCode;
import com.salect.global.swagger.ApiErrorCodes;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResponse;
import com.salect.wishlist.dto.WishlistItemResponse;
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
                    브랜드와 상품명이 같으면 같은 상품이다. 상품명의 색이 다르면 다른 상품으로 담는다.

                    - ADDED: 새로 담았다.
                    - ALREADY_IN: 이미 담겨 있다. capturedAt이 지금 가격보다 나중일 때만 가격과 분류를 바꾸고,
                      (새 분류가 ETC면 분류는 그대로 둔다) 판매가가 바뀌었으면 previousSalePrice에 이전 판매가를 준다.

                    category를 보내지 않으면 ETC다. capturedAt은 2020-01-01T00:00:00Z부터 받는다.
                    상품명이나 가격을 사용자가 직접 입력했으면 isManualInput을 true로 보낸다.
                    item.priceComparison의 뜻은 위시리스트 조회와 같다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.WISHLIST_LIMIT_EXCEEDED})
    WishlistAddResponse add(Long userId, WishlistAddRequest request);

    @Operation(
            summary = "위시리스트 조회",
            description =
                    """
                    고정 상품을 먼저, 그다음 최근에 담은 순으로 전부 준다. 회원이 이름을 고쳤으면 name은 고친 이름이다.

                    priceComparison은 지금 판매가(salePrice)를 최근 180일의 가격 기록과 비교한 값이고 항상 있다.
                    브랜드와 색을 뺀 상품명이 같은 상품의 기록을 합쳐서 쓴다.

                    - reliability: INSUFFICIENT는 기록이 1건 이하, SUFFICIENT는 서로 다른 날짜 3일 이상이고
                      첫 기록과 마지막 기록이 14일 이상 떨어짐, OBSERVED는 그 사이다.
                    - lowestPrice, lowestRecordedOn: 지금 가격과 같은 기록을 뺀 나머지의 최저가와 그 날짜(한국, yyyy-MM-dd).
                      같은 가격이면 최근 날짜다.
                    - discountRate: (최저가 - 지금 판매가) / 최저가의 퍼센트를 반올림한 정수.
                      양수면 최저가보다 낮고, 음수면 비싸고, 반올림해서 0이면 거의 같다.
                    - INSUFFICIENT면 lowestPrice, lowestRecordedOn, discountRate는 모두 null이다.""")
    WishlistResponse getItems(Long userId);

    @Operation(
            summary = "위시리스트 상품의 가격 기록 조회",
            description =
                    """
                    최근 180일의 가격 기록과, 지금 판매가를 그 기록과 비교한 값을 준다. 날짜는 모두 한국 날짜(yyyy-MM-dd)다.
                    브랜드와 색을 뺀 상품명이 같은 상품의 기록을 합치고, 날짜와 판매가가 같으면 한 건으로 본다.
                    reliability, lowestPrice, lowestRecordedOn, discountRate는 목록의 priceComparison과 같은 값이다.

                    - discountRate: 양수면 최저가보다 낮고, 음수면 비싸다.
                    - INSUFFICIENT면 lowest로 시작하는 값, highest로 시작하는 값, discountRate는 모두 null이고
                      records는 0~1건이다.
                    - lowestColorName, highestColorName, records의 colorName: 상품명에 적힌 색이다.
                      여러 색을 묶은 상품은 "5 COLOR"처럼 적힌 그대로고, 색이 없으면 null이다.
                    - isOtherColorIncluded: records에 내 상품과 색 이름이 다른 기록이 있으면 true다.
                    - records: 최근 날짜부터, 같은 날은 낮은 가격부터 준다.
                      - changeAmount: 바로 전 기록(다음 순서)보다 오른 금액. 내렸으면 음수고, 가장 오래된 기록은 null이다.
                      - isAddedDay: 상품을 담은 날의 기록. 그날 기록이 여럿이면 지금 판매가와 같은 기록만 true다.
                      - isLowest, isHighest: 최저가와 최고가로 고른 기록 하나씩만 true다.

                    없는 상품과 남의 상품은 똑같이 W001이다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.WISHLIST_ITEM_NOT_FOUND})
    WishlistPriceRecordsResponse getPriceRecords(Long userId, Long itemId);

    @Operation(
            summary = "위시리스트 상품 수정",
            description =
                    """
                    보낸 값만 바꾸고 바뀐 상품을 준다. 고친 이름과 가격은 본인에게만 보인다.
                    salePrice를 고치면 couponPrice는 비운다. optionText는 빈 문자열을 보내면 지운다.
                    없는 상품과 남의 상품은 똑같이 W001이다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.WISHLIST_ITEM_NOT_FOUND})
    WishlistItemResponse update(Long userId, Long itemId, WishlistUpdateRequest request);

    @Operation(
            summary = "위시리스트 상품 삭제",
            description = "한 번에 500개까지 지운다. 없는 상품과 남의 상품은 건너뛰고 204를 준다. 예: ids=1,2,3")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE})
    void delete(Long userId, List<Long> ids);
}
