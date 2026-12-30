package com.salect.combination.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 저장한 조합에 새로 담을 위시리스트 상품 전체. */
public record SavedCombinationItemsUpdateRequest(
        @NotNull @Size(min = 1, max = 500) List<@NotNull Long> wishlistItemIds) {}
