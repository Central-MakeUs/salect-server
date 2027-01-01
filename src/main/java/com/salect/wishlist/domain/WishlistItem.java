package com.salect.wishlist.domain;

import com.salect.global.common.entity.BaseTimeEntity;
import com.salect.product.domain.LatestPrice;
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
import java.time.Duration;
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

    /** 가격이 바뀐 것을 보여 주는 기간. */
    private static final Duration PRICE_CHANGE_SHOWN = Duration.ofDays(7);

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

    /** 처음 담을 때 잘못 읽힌 단어를 고쳤으면 고치기 전 이름. 그 뒤로 바뀌지 않고, 고치지 않았으면 null이다. */
    private String misreadName;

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

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WishlistPriceSource priceSource;

    /** 변화를 견주는 담았을 때 가격. 직접 입력해 담았거나, 확인을 기다리는 가격으로 담을 때 최근 가격을 몰랐으면 캡처하거나 확인할 때까지 null이다. */
    private Integer addedPrice;

    /** 지금 가격으로 바뀐 시각. 담은 뒤 바뀌지 않았으면 null이다. */
    private Instant priceChangedAt;

    /** 다른 사람의 가격을 따라가기 전에 내가 본 판매가. 따라간 상태(FOLLOWED)가 아니면 null이다. */
    private Integer ownPrice;

    private Instant ownPricedAt;

    public WishlistItem(
            Long userId,
            Product product,
            String truncatedName,
            String misreadName,
            SourcedCategory category,
            String subCategory,
            int salePrice,
            Integer couponPrice,
            Instant capturedAt,
            boolean isManualInput,
            Integer addedPrice,
            boolean isPriceCheckNeeded,
            boolean isRecordableOnConfirm,
            boolean isAddedPriceRecorded) {
        this.userId = userId;
        this.product = product;
        this.truncatedName = truncatedName;
        this.misreadName = misreadName;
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
        this.priceSource =
                isManualInput ? WishlistPriceSource.EDITED : WishlistPriceSource.CAPTURED;
        this.addedPrice = addedPrice;
    }

    /** 회원에게 보여 줄 이름. 고친 이름이 있으면 그 이름이다. */
    public String getDisplayName() {
        return customName != null ? customName : product.getName();
    }

    /** 잘린 이름으로 담았고 아직 어느 상품인지 모르는지. */
    public boolean isUnlinked() {
        return truncatedName != null && product.isNameTruncated();
    }

    public boolean isFollowing() {
        return priceSource == WishlistPriceSource.FOLLOWED;
    }

    /** 내가 마지막으로 본 판매가. 다른 사람의 가격을 따라갔으면 그 전의 가격이다. */
    public int getSeenPrice() {
        return isFollowing() ? ownPrice : salePrice;
    }

    /** 내가 마지막으로 본 가격이 이 캡처의 것인지. 쿠폰가는 따라갈 때 비우므로, 따라갔으면 견주지 않는다. */
    public boolean isSeenBy(int salePrice, Integer couponPrice, Instant capturedAt) {
        return getSeenPrice() == salePrice
                && getSeenAt().equals(capturedAt)
                && (isFollowing() || Objects.equals(this.couponPrice, couponPrice));
    }

    /** {@link #getSeenPrice()}를 본 시각. */
    public Instant getSeenAt() {
        return isFollowing() ? ownPricedAt : pricedAt;
    }

    /** 잘린 이름으로 담은 상품이 어느 상품인지 알게 됐다. 잘린 이름으로 채운 분류는 그 상품의 분류(guessed)로 다시 채운다. */
    public void linkTo(Product product, ProductCategory guessed) {
        this.product = product;
        if (categorySource == CategorySource.GUESSED) {
            this.category = guessed;
        }
    }

    /**
     * 다시 캡처한 가격과 분류를 반영한다. 늦게 도착한 옛 캡처가 새 값을 덮지 않도록, 지금 가격보다 나중 것만 받는다. 따라간 가격과는 시각이 같아도 받는다. 따라간
     * 가격보다 먼저 찍었지만 내가 본 가격보다 나중이면, 보이는 가격은 두고 내가 본 가격과 분류만 바꾼다. 분류는 더 믿을 만한 기존 분류를 덮지 않는다.
     */
    public void recapture(
            SourcedCategory category,
            String subCategory,
            int salePrice,
            Integer couponPrice,
            Instant capturedAt,
            boolean isManualInput,
            boolean isPriceCheckNeeded,
            boolean isRecordableOnConfirm) {
        if (!capturedAt.isAfter(getSeenAt())) {
            return;
        }
        replaceCategory(category, subCategory);
        if (!isNewer(capturedAt)) {
            this.ownPrice = salePrice;
            this.ownPricedAt = capturedAt;
            return;
        }
        boolean isEdited = priceSource == WishlistPriceSource.EDITED;
        if (!isManualInput) {
            fillAddedPrice(isPriceCheckNeeded ? null : salePrice);
        }
        if (isEdited || salePrice != this.salePrice) {
            this.priceChangedAt = capturedAt;
        }
        this.salePrice = salePrice;
        this.couponPrice = couponPrice;
        this.pricedAt = capturedAt;
        this.priceSource =
                isManualInput ? WishlistPriceSource.EDITED : WishlistPriceSource.CAPTURED;
        this.isPriceCheckNeeded = isPriceCheckNeeded;
        this.isRecordableOnConfirm = isRecordableOnConfirm;
        clearOwnPrice();
    }

    private void replaceCategory(SourcedCategory category, String subCategory) {
        if (category.source().canReplace(categorySource)) {
            this.category = category.category();
            this.categorySource = category.source();
            this.subCategory = subCategory;
        }
    }

    /**
     * 다른 회원이나 운영진이 더 나중에 본 가격으로 바꾼다. 회원이 고친 가격은 바꾸지 않는다. 쿠폰가는 옛 판매가 기준이라 비우고, 내가 캡처한 가격이 아니므로 확인도
     * 기다리지 않는다. 판매가가 같으면 아무것도 바꾸지 않는다. 가격을 바꿨으면 true다.
     *
     * @param latest 아직 본 가격이 없으면 null
     */
    public boolean follow(LatestPrice latest) {
        if (latest == null
                || priceSource == WishlistPriceSource.EDITED
                || latest.getSalePrice() == salePrice
                || !isNewer(latest.getPricedAt())) {
            return false;
        }
        fillAddedPrice(latest.getSalePrice());
        // 그 가격으로 바뀐 뒤에 내가 다른 가격을 봤으면, 내게는 그 뒤에 바뀐 것이다. 확인하지 않은 가격은 잘못 읽었을 수 있어 본 것으로 치지 않는다
        this.priceChangedAt =
                isPriceCheckNeeded || latest.getChangedAt().isAfter(pricedAt)
                        ? latest.getChangedAt()
                        : pricedAt;
        if (!isFollowing()) {
            this.ownPrice = salePrice;
            this.ownPricedAt = pricedAt;
        }
        this.salePrice = latest.getSalePrice();
        this.couponPrice = null;
        this.pricedAt = latest.getPricedAt();
        this.priceSource = WishlistPriceSource.FOLLOWED;
        this.isPriceCheckNeeded = false;
        return true;
    }

    // 운영진이 지난 날 가격을 정정하면 시각이 그날 0시로 같다. 이미 따라간 가격은 그때도 정정한 값으로 바꾼다
    private boolean isNewer(Instant seenAt) {
        return isFollowing() ? !seenAt.isBefore(pricedAt) : seenAt.isAfter(pricedAt);
    }

    private void clearOwnPrice() {
        this.ownPrice = null;
        this.ownPricedAt = null;
    }

    /** 담았을 때 가격을 모르면, 가격을 바꾸기 전에 채운다. 바뀌기 전 가격이 고쳤거나 확인하지 않은 것이면 새 가격(newPrice)을 쓴다. */
    private void fillAddedPrice(Integer newPrice) {
        if (addedPrice == null) {
            boolean isReliable = priceSource != WishlistPriceSource.EDITED && !isPriceCheckNeeded;
            this.addedPrice = isReliable ? Integer.valueOf(salePrice) : newPrice;
        }
    }

    /** 담았을 때와 달라진 가격을 회원에게 보여 줄지. 바뀐 지 정확히 7일까지 보여 준다. */
    public boolean isPriceChangeShown(Instant now) {
        return priceSource != WishlistPriceSource.EDITED
                && !isPriceCheckNeeded
                && addedPrice != null
                && addedPrice != salePrice
                && priceChangedAt != null
                && !priceChangedAt.isBefore(now.minus(PRICE_CHANGE_SHOWN));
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
            this.priceSource = WishlistPriceSource.EDITED;
            this.priceChangedAt = now;
            this.isPriceCheckNeeded = false;
            clearOwnPrice();
        }
    }

    /** 회원이 지금 가격을 확인했다. isRecorded는 그 가격을 가격 기록에 넣었는지다. */
    public void confirmPrice(boolean isRecorded) {
        this.isPriceCheckNeeded = false;
        if (isPriceUnchangedSinceAdded()) {
            this.addedPrice = salePrice;
            this.isAddedPriceRecorded |= isRecorded;
        }
        fillAddedPrice(salePrice);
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
