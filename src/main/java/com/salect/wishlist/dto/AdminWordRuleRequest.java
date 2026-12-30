package com.salect.wishlist.dto;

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

/** 등록할 묶음 규칙 하나. 이름에 namePart가 있고 마지막 단어가 lastWord면 category로 바꾼다. brand가 null이면 모든 브랜드에 쓴다. */
public record AdminWordRuleRequest(
        // 빈 값을 모든 브랜드로 보면 잘못 적은 규칙이 모든 상품에 쓰인다
        @Size(min = 1, max = RegisteredCategoryRule.MAX_BRAND_LENGTH) @StorableText String brand,
        @NotBlank @Size(max = RegisteredCategoryRule.MAX_NAME_PART_LENGTH) @StorableText
                String namePart,
        @NotBlank @Size(max = RegisteredCategoryRule.MAX_LAST_WORD_LENGTH) @StorableText
                String lastWord,
        @JsonDeserialize(using = StrictCategoryDeserializer.class) @NotNull
                ProductCategory category) {

    // 담은 상품의 브랜드·상품명과 같은 방법으로 정리한다
    public AdminWordRuleRequest {
        brand = ProductText.normalize(brand);
        namePart = ProductText.normalize(namePart);
        lastWord = ProductText.normalize(lastWord);
    }

    /** 이 값이 같으면 같은 상품에 맞는 규칙이다. */
    List<String> condition() {
        return Arrays.asList(
                CategoryText.brandKey(brand),
                namePart == null ? null : CategoryText.normalize(namePart),
                lastWord == null ? null : CategoryText.withoutSpaces(lastWord));
    }

    public RegisteredCategoryRule toRule() {
        return RegisteredCategoryRule.ofWord(brand, namePart, lastWord, category);
    }
}
