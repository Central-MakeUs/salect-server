package com.salect.wishlist.dto;

import com.salect.wishlist.domain.RegisteredCategoryRule;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

/** 등록할 분류 규칙 전체. 없는 종류는 빈 목록을 보낸다. */
public record AdminCategoryRuleRequest(
        @NotNull @Size(max = MAX_RULES) List<@NotNull @Valid AdminModelRuleRequest> models,
        @NotNull @Size(max = MAX_RULES) List<@NotNull @Valid AdminBrandRuleRequest> brands,
        @NotNull @Size(max = MAX_RULES) List<@NotNull @Valid AdminWordRuleRequest> words) {

    /** 종류마다 등록할 수 있는 수. 분류를 채울 때마다 모두 읽으므로 끝없이 늘지 않게 한다. */
    private static final int MAX_RULES = 1_000;

    @AssertTrue(message = "브랜드와 모델명이 같은 규칙이 있습니다")
    public boolean isModelUnique() {
        return isUnique(models, AdminModelRuleRequest::condition);
    }

    @AssertTrue(message = "브랜드가 같은 규칙이 있습니다")
    public boolean isBrandUnique() {
        return isUnique(brands, AdminBrandRuleRequest::condition);
    }

    @AssertTrue(message = "브랜드, 이름 속 말, 마지막 단어가 모두 같은 규칙이 있습니다")
    public boolean isWordUnique() {
        return isUnique(words, AdminWordRuleRequest::condition);
    }

    /** 보낸 순서대로다. */
    public List<RegisteredCategoryRule> toRules() {
        return Stream.of(
                        models.stream().map(AdminModelRuleRequest::toRule),
                        brands.stream().map(AdminBrandRuleRequest::toRule),
                        words.stream().map(AdminWordRuleRequest::toRule))
                .flatMap(Function.identity())
                .toList();
    }

    /** null은 @NotNull이 알리므로 빼고 센다. */
    private static <T> boolean isUnique(List<T> rules, Function<T, ?> condition) {
        if (rules == null) {
            return true;
        }
        List<T> present = rules.stream().filter(Objects::nonNull).toList();
        return present.stream().map(condition).distinct().count() == present.size();
    }
}
