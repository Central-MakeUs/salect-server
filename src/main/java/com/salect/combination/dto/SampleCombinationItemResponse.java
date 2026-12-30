package com.salect.combination.dto;

import com.salect.wishlist.domain.ProductCategory;
import io.swagger.v3.oas.annotations.media.Schema;

/** 예시 조합에 든 상품 하나. */
public record SampleCombinationItemResponse(
        @Schema(nullable = true, description = "보낸 items에서 몇 번째 상품인지(0부터). 예시 상품이면 null이다.")
                Integer requestIndex,
        @Schema(description = "서버가 채운 예시 상품인지.") boolean isSample,
        @Schema(nullable = true) String brand,
        String name,
        ProductCategory category,
        @Schema(description = "판매가(원). 화면의 판매가는 couponPrice이고, null이면 이 값이다.") int salePrice,
        @Schema(nullable = true, description = "상품 쿠폰을 적용한 가격(원). 없으면 null이다.") Integer couponPrice,
        @Schema(description = "추가 할인 예상가(원). 상품 쿠폰과 주문 쿠폰 할인의 몫을 뺀 값이다.") int expectedPrice) {}
