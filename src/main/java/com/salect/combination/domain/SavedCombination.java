package com.salect.combination.domain;

import com.salect.global.common.entity.BaseTimeEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원이 저장한 조합. 어떤 상품을 골랐는지만 남기고, 금액은 볼 때마다 지금 가격과 쿠폰으로 다시 계산한다. */
@Entity
@Table(name = "saved_combinations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SavedCombination extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SavedCombinationKind kind;

    /** 저장할 때의 예산(원). 정하지 않았으면 null이다. */
    private Integer budget;

    /** 저장할 때의 상품 수. 위시리스트에서 지운 상품은 items에서 빠져도 여기에는 남는다. */
    @Column(nullable = false)
    private int itemCount;

    /** 마지막으로 저장하거나 상품을 바꾼 시각. */
    @Column(nullable = false)
    private Instant savedAt;

    @OneToMany(mappedBy = "savedCombination", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SavedCombinationItem> items = new ArrayList<>();

    /**
     * @param expectedPrices 상품 번호별 추가 할인 예상가
     */
    public SavedCombination(
            Long userId,
            SavedCombinationKind kind,
            Integer budget,
            Map<Long, Integer> expectedPrices,
            Instant savedAt) {
        this.userId = userId;
        this.kind = kind;
        replaceItems(budget, expectedPrices, savedAt);
    }

    public boolean isSame(SavedCombinationKind kind, Set<Long> wishlistItemIds) {
        return this.kind == kind && getWishlistItemIds().equals(wishlistItemIds);
    }

    /** 보낸 상품으로 전체를 바꾼다. 지금 상품과 다르면 추천받은 조합이 아니므로 CUSTOM이 된다. */
    public void changeItems(Integer budget, Map<Long, Integer> expectedPrices, Instant savedAt) {
        if (!getWishlistItemIds().equals(expectedPrices.keySet())) {
            kind = SavedCombinationKind.CUSTOM;
        }
        replaceItems(budget, expectedPrices, savedAt);
    }

    /** 같은 예산으로 다시 추천한 같은 종류의 더 싼 조합으로 바꾼다. 상품이 달라도 종류와 예산은 그대로다. */
    public void changeToCheaper(Map<Long, Integer> expectedPrices, Instant savedAt) {
        replaceItems(budget, expectedPrices, savedAt);
    }

    public Set<Long> getWishlistItemIds() {
        return items.stream()
                .map(SavedCombinationItem::getWishlistItemId)
                .collect(Collectors.toSet());
    }

    /**
     * 남아 있는 상품의 추가 할인 예상가가 하나라도 저장할 때와 다른지. 상품 가격, 쿠폰, 등급 중 무엇이 바뀌어도 달라진다.
     *
     * @param expectedPrices 지금의 상품 번호별 추가 할인 예상가
     */
    boolean hasChangedPrice(Map<Long, Integer> expectedPrices) {
        return items.stream()
                .filter(item -> expectedPrices.containsKey(item.getWishlistItemId()))
                .anyMatch(
                        item ->
                                expectedPrices.get(item.getWishlistItemId())
                                        != item.getSavedExpectedPrice());
    }

    // 모두 지우고 다시 넣으면 추가가 삭제보다 먼저 실행돼 유니크 제약에 걸리므로, 남는 상품의 행은 그대로 쓴다
    private void replaceItems(Integer budget, Map<Long, Integer> expectedPrices, Instant savedAt) {
        this.budget = budget;
        this.itemCount = expectedPrices.size();
        this.savedAt = savedAt;
        items.removeIf(item -> !expectedPrices.containsKey(item.getWishlistItemId()));
        Map<Long, SavedCombinationItem> remaining = new HashMap<>();
        items.forEach(item -> remaining.put(item.getWishlistItemId(), item));
        expectedPrices.forEach(
                (wishlistItemId, expectedPrice) -> {
                    SavedCombinationItem item = remaining.get(wishlistItemId);
                    if (item == null) {
                        items.add(new SavedCombinationItem(this, wishlistItemId, expectedPrice));
                    } else {
                        item.changeSavedExpectedPrice(expectedPrice);
                    }
                });
    }
}
