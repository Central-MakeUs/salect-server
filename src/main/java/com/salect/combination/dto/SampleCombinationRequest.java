package com.salect.combination.dto;

import com.salect.global.common.json.MaxItems;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 예시 조합을 계산할 상품들. 요청은 읽으면서 개수를 세고, 설정에서 만든 목록은 @Size로 검사한다. */
public record SampleCombinationRequest(
        @NotNull @Size(max = MAX_ITEMS) @MaxItems(MAX_ITEMS)
                List<@NotNull @Valid SampleCombinationItemRequest> items) {

    private static final int MAX_ITEMS = 100;
}
