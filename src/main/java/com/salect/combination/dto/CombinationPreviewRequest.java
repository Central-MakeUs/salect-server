package com.salect.combination.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 금액을 계산할 위시리스트 상품들. */
public record CombinationPreviewRequest(
        @NotNull @Size(max = 500) List<@NotNull Long> wishlistItemIds) {}
