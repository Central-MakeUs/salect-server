package com.salect.product.service;

import com.salect.product.domain.PriceReliability;
import java.time.LocalDate;

/** 지금 판매가를 가격 기록과 비교한 결과. 기록이 부족하면(INSUFFICIENT) 최저·최고와 할인율은 null이다. */
public record PriceComparison(
        PriceReliability reliability,
        int recordCount,
        Integer lowestPrice,
        LocalDate lowestRecordedOn,
        Integer highestPrice,
        LocalDate highestRecordedOn,
        Integer discountRate) {}
