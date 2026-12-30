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
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원이 담은 상품 하나. 분류와 회원이 고친 이름·가격은 여기에만 남고 공용 상품에는 반영하지 않는다. */
@Entity
@Table(name = "wishlist_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WishlistItem extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    /** 잘린 이름으로 담았으면 그때의 이름. 전체 이름의 상품으로 이어진 뒤에도 남는다. 전체 이름으로 담았으면 null이다. */
    private String truncatedName;

    private String customName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProductCategory category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CategorySource categorySource;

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

    /** 지금 가격이 보통 가격과 크게 달라, 회원이 확인하기 전까지 가격 기록에 넣지 않은 상태. */
    @Column(nullable = false)
    private boolean isPriceCheckNeeded;

    /** 지금 가격을 회원이 맞다고 확인하면 가격 기록에 넣어도 되는지. 담을 때의 판단이라 나중에 확인해도 바뀌지 않는다. */
    @Column(nullable = false)
    private boolean isRecordableOnConfirm;

    /** 처음 담은 가격이 가격 기록에 들어갔는지. 확인을 기다리거나, 기록하지 않는 캡처·직접 입력이거나, 데모 회원이 담았으면 false다. */
    @Column(nullable = false)
    private boolean isAddedPriceRecorded;

    public WishlistItem(
            Long userId,
            Product product,
            String truncatedName,
            SourcedCategory category,
            String subCategory,
            int salePrice,
            Integer couponPrice,
            Instant capturedAt,
            boolean isPriceCheckNeeded,
            boolean isRecordableOnConfirm,
            boolean isAddedPriceRecorded) {
        this.userId = userId;
        this.product = product;
        this.truncatedName = truncatedName;
        this.category = category.category();
        this.categorySource = category.source();
        this.subCategory = subCategory;
        this.salePrice = salePrice;
        this.couponPrice = couponPrice;
        this.pricedAt = capturedAt;
        this.addedAt = capturedAt;
        this.isPriceCheckNeeded = isPriceCheckNeeded;
        this.isRecordableOnConfirm = isRecordableOnConfirm;
        this.isAddedPriceRecorded = isAddedPriceRecorded;
    }

    /** 회원에게 보여 줄 이름. 고친 이름이 있으면 그 이름이다. */
    public String getDisplayName() {
        return customName != null ? customName : product.getName();
    }

    /** 잘린 이름으로 담았고 아직 어느 상품인지 모르는지. */
    public boolean isUnlinked() {
        return truncatedName != null && product.isNameTruncated();
    }

    /** 잘린 이름으로 담은 상품이 어느 상품인지 알게 됐다. 잘린 이름으로 채운 분류는 그 상품의 분류(guessed)로 다시 채운다. */
    public void linkTo(Product product, ProductCategory guessed) {
        this.product = product;
        if (categorySource == CategorySource.GUESSED) {
            this.category = guessed;
        }
    }

    /**
     * 다시 캡처한 가격과 분류를 반영한다. 늦게 도착한 옛 캡처가 새 값을 덮지 않도록, 지금 가격보다 나중 것만 받는다. 분류는 더 믿을 만한 기존 분류를 덮지 않는다.
     */
    public void recapture(
            SourcedCategory category,
            String subCategory,
            int salePrice,
            Integer couponPrice,
            Instant capturedAt,
            boolean isPriceCheckNeeded,
            boolean isRecordableOnConfirm) {
        if (!capturedAt.isAfter(pricedAt)) {
            return;
        }
        this.salePrice = salePrice;
        this.couponPrice = couponPrice;
        this.pricedAt = capturedAt;
        this.isPriceCheckNeeded = isPriceCheckNeeded;
        this.isRecordableOnConfirm = isRecordableOnConfirm;
        if (category.source().canReplace(categorySource)) {
            this.category = category.category();
            this.categorySource = category.source();
            this.subCategory = subCategory;
        }
    }

    /** 회원이 분류를 바꾼다. 2단계 분류는 옛 분류의 것이라 비운다. 지금과 같은 분류를 골라도 회원이 정한 것으로 본다. */
    public void changeCategory(ProductCategory category) {
        if (category != this.category) {
            this.category = category;
            this.subCategory = null;
        }
        this.categorySource = CategorySource.EDITED;
    }

    /** 회원이 판매가를 고친다. 쿠폰가는 옛 판매가 기준이라 비우고, 캡처한 가격이 아니므로 확인도 기다리지 않는다. 지금과 같은 값이면 고친 것이 아니다. */
    public void changeSalePrice(int salePrice, Instant now) {
        if (salePrice != this.salePrice) {
            this.salePrice = salePrice;
            this.couponPrice = null;
            this.pricedAt = now;
            this.isPriceCheckNeeded = false;
        }
    }

    /** 회원이 지금 가격을 확인했다. isRecorded는 그 가격을 가격 기록에 넣었는지다. */
    public void confirmPrice(boolean isRecorded) {
        this.isPriceCheckNeeded = false;
        if (isRecorded && isPriceUnchangedSinceAdded()) {
            this.isAddedPriceRecorded = true;
        }
    }

    /** 지금 가격이 이 캡처에서 온 것인지. 같은 캡처를 다시 보낸 때도 true다. */
    public boolean isPricedBy(int salePrice, Integer couponPrice, Instant capturedAt) {
        return this.salePrice == salePrice
                && Objects.equals(this.couponPrice, couponPrice)
                && this.pricedAt.equals(capturedAt);
    }

    /** 처음 담은 뒤로 가격을 고치거나 다시 캡처하지 않았는지. */
    public boolean isPriceUnchangedSinceAdded() {
        return pricedAt.equals(addedAt);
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
