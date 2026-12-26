package com.salect.coupon.domain;

import com.salect.global.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원이 따로 가진, 주문 전체에 쓰는 쿠폰 한 장. 할인액과 할인율 중 하나만 있고, 최대 할인액은 할인율일 때만 있다. */
@Entity
@Table(name = "owned_coupons")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OwnedCoupon extends BaseTimeEntity {

    public static final int MAX_NAME_LENGTH = 50;
    public static final int MAX_AMOUNT = 100_000_000;
    public static final int MAX_COUNT = 100;
    public static final int MAX_DISCOUNT_RATE = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private String name;

    /** 할인액(원). 할인율 쿠폰이면 null이다. */
    private Integer discountAmount;

    /** 할인율(%). 할인액 쿠폰이면 null이다. */
    private Integer discountRate;

    /** 최소 주문 금액(원). 조건이 없으면 null이다. */
    private Integer minAmount;

    /** 최소 상품 개수. 조건이 없으면 null이다. */
    private Integer minCount;

    /** 최대 할인액(원). 정하지 않았으면 null이다. */
    private Integer maxDiscountAmount;

    /** 이날(한국 날짜)까지 쓸 수 있다. */
    @Column(nullable = false)
    private LocalDate validUntil;

    public OwnedCoupon(
            Long userId,
            String name,
            Integer discountAmount,
            Integer discountRate,
            Integer minAmount,
            Integer minCount,
            Integer maxDiscountAmount,
            LocalDate validUntil) {
        this.userId = userId;
        change(
                name,
                discountAmount,
                discountRate,
                minAmount,
                minCount,
                maxDiscountAmount,
                validUntil);
    }

    /** 쿠폰 내용을 모두 바꾼다. null이면 그 값을 비운다. */
    public void change(
            String name,
            Integer discountAmount,
            Integer discountRate,
            Integer minAmount,
            Integer minCount,
            Integer maxDiscountAmount,
            LocalDate validUntil) {
        this.name = name;
        this.discountAmount = discountAmount;
        this.discountRate = discountRate;
        this.minAmount = minAmount;
        this.minCount = minCount;
        this.maxDiscountAmount = maxDiscountAmount;
        this.validUntil = validUntil;
    }

    /** today는 한국 날짜다. 만료일 당일은 아직 쓸 수 있다. */
    public boolean isExpired(LocalDate today) {
        return validUntil.isBefore(today);
    }
}
