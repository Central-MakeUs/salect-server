package com.salect.combination.dto;

import com.salect.global.common.json.StrictBooleanDeserializer;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 저장한 조합에 새로 담을 위시리스트 상품 전체. isCheaperCombination을 보내지 않으면 false로 본다. */
public record SavedCombinationItemsUpdateRequest(
        @NotNull @Size(min = 1, max = 500) List<@NotNull Long> wishlistItemIds,
        @Schema(
                        nullable = true,
                        description =
                                "저장한 조합 조회의 cheaperCombination에 있는 상품으로 바꿀 때 true. 보내지 않거나 null이면"
                                        + " false다.")
                @JsonDeserialize(using = StrictBooleanDeserializer.class)
                Boolean isCheaperCombination) {

    public SavedCombinationItemsUpdateRequest {
        isCheaperCombination = Boolean.TRUE.equals(isCheaperCombination);
    }
}
