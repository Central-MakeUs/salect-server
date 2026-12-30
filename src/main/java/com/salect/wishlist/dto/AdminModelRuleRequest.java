package com.salect.wishlist.dto;

import com.salect.global.common.json.StrictBooleanDeserializer;
import com.salect.global.common.validation.StorableText;
import com.salect.product.domain.ProductText;
import com.salect.wishlist.domain.CategoryText;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.domain.RegisteredCategoryRule;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Arrays;
import java.util.List;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 등록할 모델명 규칙 하나. isBeforeWords면 이름 속 단어보다 먼저 본다. */
public record AdminModelRuleRequest(
        @NotBlank @Size(max = RegisteredCategoryRule.MAX_BRAND_LENGTH) @StorableText String brand,
        @NotBlank @Size(max = RegisteredCategoryRule.MAX_NAME_PART_LENGTH) @StorableText
                String model,
        @JsonDeserialize(using = StrictCategoryDeserializer.class) @NotNull
                ProductCategory category,
        @JsonDeserialize(using = StrictBooleanDeserializer.class) @NotNull Boolean isBeforeWords) {

    // 담은 상품의 브랜드·상품명과 같은 방법으로 정리한다
    public AdminModelRuleRequest {
        brand = ProductText.normalize(brand);
        model = ProductText.normalize(model);
    }

    /** 이 값이 같으면 같은 상품에 맞는 규칙이다. */
    List<String> condition() {
        return Arrays.asList(
                CategoryText.brandKey(brand),
                model == null ? null : CategoryText.withoutSpaces(model));
    }

    public RegisteredCategoryRule toRule() {
        return RegisteredCategoryRule.ofModel(brand, model, category, isBeforeWords);
    }
}
