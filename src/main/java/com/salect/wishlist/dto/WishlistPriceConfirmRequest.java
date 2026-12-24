package com.salect.wishlist.dto;

import com.salect.product.domain.PriceRecord;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 회원이 맞다고 확인한 가격. 화면에서 본 판매가를 그대로 보낸다. */
public record WishlistPriceConfirmRequest(
        @NotNull @Min(1) @Max(PriceRecord.MAX_PRICE) Integer salePrice) {}
