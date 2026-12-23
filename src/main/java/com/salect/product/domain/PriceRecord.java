package com.salect.product.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 어느 날 관측된 상품 가격. 누구의 기록인지 알 수 없도록 회원 번호와 시각을 두지 않고 id도 무작위로 만든다. */
@Entity
@Table(name = "price_records")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PriceRecord {

    public static final int MAX_PRICE = 100_000_000;

    @Id private UUID id;

    @Column(nullable = false)
    private Long productId;

    @Column(nullable = false)
    private int salePrice;

    private Integer couponPrice;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PriceSource source;

    @Column(nullable = false)
    private LocalDate capturedOn;
}
