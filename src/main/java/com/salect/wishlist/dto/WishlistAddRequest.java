package com.salect.wishlist.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 한 번에 담을 상품들. */
public record WishlistAddRequest(
        @NotEmpty @Size(max = 200) List<@NotNull @Valid WishlistAddItemRequest> items) {}
