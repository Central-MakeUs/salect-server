package com.salect.wishlist.domain;

import com.salect.global.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 운영진이 등록한 분류 규칙 하나. 종류마다 쓰지 않는 값은 null이나 false다. */
@Entity
@Table(name = "category_rules")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RegisteredCategoryRule extends BaseTimeEntity {

    public static final int MAX_BRAND_LENGTH = 100;
    public static final int MAX_NAME_PART_LENGTH = 100;
    public static final int MAX_LAST_WORD_LENGTH = 50;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CategoryRuleType type;

    /** WORD에서 null이면 모든 브랜드에 쓴다. */
    private String brand;

    /** MODEL은 모델명, WORD는 이름에 함께 있어야 하는 말. */
    private String namePart;

    private String lastWord;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProductCategory category;

    @Column(nullable = false)
    private boolean isBeforeWords;

    @Column(nullable = false)
    private boolean isUsableWhenTruncated;

    private RegisteredCategoryRule(CategoryRuleType type, String brand, ProductCategory category) {
        this.type = type;
        this.brand = brand;
        this.category = category;
    }

    public static RegisteredCategoryRule ofModel(
            String brand, String model, ProductCategory category, boolean isBeforeWords) {
        RegisteredCategoryRule rule =
                new RegisteredCategoryRule(CategoryRuleType.MODEL, brand, category);
        rule.namePart = model;
        rule.isBeforeWords = isBeforeWords;
        return rule;
    }

    public static RegisteredCategoryRule ofBrand(
            String brand, ProductCategory category, boolean isUsableWhenTruncated) {
        RegisteredCategoryRule rule =
                new RegisteredCategoryRule(CategoryRuleType.BRAND, brand, category);
        rule.isUsableWhenTruncated = isUsableWhenTruncated;
        return rule;
    }

    public static RegisteredCategoryRule ofWord(
            String brand, String namePart, String lastWord, ProductCategory category) {
        RegisteredCategoryRule rule =
                new RegisteredCategoryRule(CategoryRuleType.WORD, brand, category);
        rule.namePart = namePart;
        rule.lastWord = lastWord;
        return rule;
    }
}
