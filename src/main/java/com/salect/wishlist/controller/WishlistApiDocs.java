package com.salect.wishlist.controller;

import com.salect.global.error.ErrorCode;
import com.salect.global.swagger.ApiErrorCodes;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResponse;
import com.salect.wishlist.dto.WishlistItemResponse;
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
                    상품명이나 가격을 사용자가 직접 입력했으면 isManualInput을 true로 보낸다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE, ErrorCode.WISHLIST_LIMIT_EXCEEDED})
    WishlistAddResponse add(Long userId, WishlistAddRequest request);

    @Operation(
            summary = "위시리스트 조회",
            description = "고정 상품을 먼저, 그다음 최근에 담은 순으로 전부 준다. 회원이 이름을 고쳤으면 name은 고친 이름이다.")
    WishlistResponse getItems(Long userId);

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
