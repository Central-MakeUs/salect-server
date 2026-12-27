package com.salect.pricing.service;

import com.salect.pricing.domain.UnitPricing;
import com.salect.user.domain.User;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 무신사 등급별 할인율(%) 설정. 1등급부터 차례로 적는다. 값이 잘못되면 금액이 모두 틀리므로 서버가 뜨지 않게 한다. */
@ConfigurationProperties("salect.musinsa-grade")
public record GradeDiscountProperties(List<BigDecimal> discountRates) {

    private static final BigDecimal MAX_RATE = BigDecimal.valueOf(100);
    private static final int MAX_SCALE = 2;

    public GradeDiscountProperties {
        if (discountRates == null
                || discountRates.size() != User.MAX_MUSINSA_GRADE
                || !discountRates.stream().allMatch(GradeDiscountProperties::isValid)) {
            throw new IllegalStateException(
                    "등급 할인율(salect.musinsa-grade.discount-rates)은 0~100의 값 "
                            + User.MAX_MUSINSA_GRADE
                            + "개여야 하고 소수 둘째 자리까지만 쓸 수 있습니다.");
        }
    }

    /** 등급을 정하지 않아 null이면 할인하지 않는다. */
    public UnitPricing unitPricingOf(Integer grade) {
        return new UnitPricing(
                grade == null
                        ? 0
                        : discountRates.get(grade - 1).movePointRight(MAX_SCALE).intValueExact());
    }

    private static boolean isValid(BigDecimal rate) {
        return rate != null
                && rate.signum() >= 0
                && rate.compareTo(MAX_RATE) <= 0
                && rate.stripTrailingZeros().scale() <= MAX_SCALE;
    }
}
