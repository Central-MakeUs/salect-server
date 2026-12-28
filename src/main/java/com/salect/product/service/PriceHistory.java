package com.salect.product.service;

import com.salect.product.domain.PriceLevel;
import java.util.List;

/**
 * 같은 기준일로 구한 비교 결과와 가격 기록. priceLevel은 기록이 부족하거나 보통 가격이 없어 판단할 수 없으면 null이다. 기록은 최근 날짜부터, 같은 날은 낮은
 * 가격부터다.
 */
public record PriceHistory(
        PriceComparison comparison, PriceLevel priceLevel, List<RecordedPrice> records) {}
