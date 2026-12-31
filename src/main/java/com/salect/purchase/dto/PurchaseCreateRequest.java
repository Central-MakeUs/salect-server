package com.salect.purchase.dto;

import com.salect.combination.domain.SavedCombinationKind;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 구매하러 가는 조합의 종류와 위시리스트 상품들. */
public record PurchaseCreateRequest(
        @JsonDeserialize(using = StrictKindDeserializer.class) @NotNull SavedCombinationKind kind,
        @NotNull @Size(min = 1, max = 500) List<@NotNull Long> wishlistItemIds) {}
