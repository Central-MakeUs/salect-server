package com.salect.product.repository;

import java.time.LocalDate;

/** 묶인 상품 전체의 가격 기록 집계. 최저·최고는 지금 가격과 같은 기록을 뺀 값이고, 남는 기록이 없으면 null이다. */
public interface PriceSummary {

    long getRecordCount();

    long getDayCount();

    LocalDate getFirstDay();

    LocalDate getLastDay();

    Integer getLowestPrice();

    LocalDate getLowestRecordedOn();

    Integer getHighestPrice();

    LocalDate getHighestRecordedOn();
}
