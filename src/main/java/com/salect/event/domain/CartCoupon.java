package com.salect.event.domain;

import com.salect.global.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 행사의 장바구니 쿠폰 조건 하나. 할인액과 할인율 중 하나만 있고, 최대 할인액은 할인율일 때만 있다. */
@Entity
@Table(name = "cart_coupons")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CartCoupon extends BaseTimeEntity {

    public static final int MAX_AMOUNT = 100_000_000;
    public static final int MAX_COUNT = 100;
    public static final int MAX_DISCOUNT_RATE = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long eventId;

    /** 한 행사 안에서 쿠폰을 구분하는 코드. */
    @Column(nullable = false)
    private String code;

    /** 최소 주문 금액(원). 조건이 없으면 null이다. */
    private Integer minAmount;

    /** 최소 상품 개수. 조건이 없으면 null이다. */
    private Integer minCount;

    /** 할인액(원). 할인율 쿠폰이면 null이다. */
    private Integer discountAmount;

    /** 할인율(%). 할인액 쿠폰이면 null이다. */
    private Integer discountRate;

    /** 최대 할인액(원). 정하지 않았으면 null이다. */
    private Integer maxDiscountAmount;

    /** 회원이 가진 쿠폰과 함께 쓸 수 있는지. */
    @Column(nullable = false)
    private boolean isStackable;

    @Column(nullable = false)
    private Instant validFrom;

    /** 이 시각까지 쓸 수 있다. */
    @Column(nullable = false)
    private Instant validUntil;

    /** 운영진이 마지막으로 등록하거나 확인한 시각. */
    @Column(nullable = false)
    private Instant collectedAt;

    /** 조건은 비어 있다. 저장하기 전에 {@link #change}로 채운다. */
    public CartCoupon(Long eventId, String code) {
        this.eventId = eventId;
        this.code = code;
    }

    /** 조건을 모두 바꾼다. null이면 그 조건을 비운다. */
    public void change(
            Integer minAmount,
            Integer minCount,
            Integer discountAmount,
            Integer discountRate,
            Integer maxDiscountAmount,
            boolean isStackable,
            Instant validFrom,
            Instant validUntil,
            Instant collectedAt) {
        this.minAmount = minAmount;
        this.minCount = minCount;
        this.discountAmount = discountAmount;
        this.discountRate = discountRate;
        this.maxDiscountAmount = maxDiscountAmount;
        this.isStackable = isStackable;
        this.validFrom = validFrom;
        this.validUntil = validUntil;
        this.collectedAt = collectedAt;
    }
}
