package com.salect.product.service;

import java.util.List;

/** 같은 기준일로 구한 비교 결과와 가격 기록. 기록은 최근 날짜부터, 같은 날은 낮은 가격부터다. */
public record PriceHistory(PriceComparison comparison, List<RecordedPrice> records) {}
