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
import tools.jackson.databind.annotation.JsonDeserialize;

/** 등록할 브랜드 규칙 하나. isUsableWhenTruncated면 이름이 잘렸을 때도 쓴다. */
public record AdminBrandRuleRequest(
        @NotBlank @Size(max = RegisteredCategoryRule.MAX_BRAND_LENGTH) @StorableText String brand,
        @JsonDeserialize(using = StrictCategoryDeserializer.class) @NotNull
                ProductCategory category,
        @JsonDeserialize(using = StrictBooleanDeserializer.class) @NotNull
                Boolean isUsableWhenTruncated) {

    // 담은 상품의 브랜드와 같은 방법으로 정리한다
    public AdminBrandRuleRequest {
        brand = ProductText.normalize(brand);
    }

    /** 이 값이 같으면 같은 상품에 맞는 규칙이다. */
    String condition() {
        return CategoryText.brandKey(brand);
    }

    public RegisteredCategoryRule toRule() {
        return RegisteredCategoryRule.ofBrand(brand, category, isUsableWhenTruncated);
    }
}
