package com.salect.combination.dto;

import com.salect.combination.domain.SavedCombinationKind;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 저장할 조합의 종류와 위시리스트 상품들. */
public record SavedCombinationCreateRequest(
        @NotNull SavedCombinationKind kind,
        @NotNull @Size(min = 1, max = 500) List<@NotNull Long> wishlistItemIds) {}
