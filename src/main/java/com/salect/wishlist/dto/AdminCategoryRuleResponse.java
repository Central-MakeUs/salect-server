package com.salect.wishlist.dto;

/** 등록한 분류 규칙의 종류별 수. */
public record AdminCategoryRuleResponse(int modelCount, int brandCount, int wordCount) {}
