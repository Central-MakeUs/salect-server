package com.salect.wishlist.domain;

import com.salect.global.common.entity.BaseTimeEntity;
import com.salect.product.domain.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원이 담은 상품 하나. 분류와 회원이 고친 이름·가격은 여기에만 남고 공용 상품에는 반영하지 않는다. */
@Entity
@Table(name = "wishlist_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WishlistItem extends BaseTimeEntity {

    public static final int MAX_PRICE = 100_000_000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    private String customName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProductCategory category;

    private String subCategory;

    private String optionText;

    @Column(nullable = false)
    private int salePrice;

    private Integer couponPrice;

    /** 지금 가격이 정해진 시각. */
    @Column(nullable = false)
    private Instant pricedAt;

    /** 처음 담을 때 캡처한 시각. */
    @Column(nullable = false)
    private Instant addedAt;

    @Column(nullable = false)
    private boolean isMustBuy;

    public WishlistItem(
            Long userId,
            Product product,
            ProductCategory category,
            String subCategory,
            int salePrice,
            Integer couponPrice,
            Instant capturedAt) {
        this.userId = userId;
        this.product = product;
        this.category = category;
        this.subCategory = subCategory;
        this.salePrice = salePrice;
        this.couponPrice = couponPrice;
        this.pricedAt = capturedAt;
        this.addedAt = capturedAt;
    }

    /** 회원에게 보여 줄 이름. 고친 이름이 있으면 그 이름이다. */
    public String getDisplayName() {
        return customName != null ? customName : product.getName();
    }

    /**
     * 다시 캡처한 가격과 분류를 반영한다. 늦게 도착한 옛 캡처가 새 값을 덮지 않도록, 지금 가격보다 나중 것만 받는다. 분류를 읽지 못한 캡처(ETC)는 기존 분류를
     * 지우지 않는다.
     */
    public void recapture(
            ProductCategory category,
            String subCategory,
            int salePrice,
            Integer couponPrice,
            Instant capturedAt) {
        if (!capturedAt.isAfter(pricedAt)) {
            return;
        }
        this.salePrice = salePrice;
        this.couponPrice = couponPrice;
        this.pricedAt = capturedAt;
        if (category != ProductCategory.ETC) {
            this.category = category;
            this.subCategory = subCategory;
        }
    }

    /** 회원이 판매가를 고친다. 쿠폰가는 옛 판매가 기준이라 비운다. 지금과 같은 값이면 고친 것이 아니다. */
    public void changeSalePrice(int salePrice, Instant now) {
        if (salePrice != this.salePrice) {
            this.salePrice = salePrice;
            this.couponPrice = null;
            this.pricedAt = now;
        }
    }

    public void rename(String customName) {
        this.customName = customName;
    }

    /** 빈 메모는 지운 것으로 본다. */
    public void changeOptionText(String optionText) {
        this.optionText = optionText.isBlank() ? null : optionText;
    }

    public void changeMustBuy(boolean isMustBuy) {
        this.isMustBuy = isMustBuy;
    }
}
