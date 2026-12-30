package com.salect.product.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 상품마다 하나인, 가장 최근에 본 판매가. 누구의 가격인지 남기지 않으며 쓰기는 SQL로만 한다. */
@Entity
@Table(name = "product_prices")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LatestPrice {

    @Id private Long productId;

    @Column(nullable = false)
    private int salePrice;

    /** 이 가격을 본 시각. */
    @Column(nullable = false)
    private Instant pricedAt;

    /** 지금 판매가로 바뀐 시각. 같은 가격을 다시 봐도 그대로다. */
    @Column(nullable = false)
    private Instant changedAt;

    public LatestPrice(Long productId, int salePrice, Instant pricedAt, Instant changedAt) {
        this.productId = productId;
        this.salePrice = salePrice;
        this.pricedAt = pricedAt;
        this.changedAt = changedAt;
    }
}
