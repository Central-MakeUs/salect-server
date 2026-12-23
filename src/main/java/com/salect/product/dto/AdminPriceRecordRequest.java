package com.salect.product.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 한 번에 등록할 가격들. */
public record AdminPriceRecordRequest(
        @NotEmpty @Size(max = 500) List<@NotNull @Valid AdminPriceRecordItemRequest> items) {}
