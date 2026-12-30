package com.salect.combination.domain;

import com.salect.global.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 저장한 조합에 든 상품 하나. 위시리스트에서 상품을 지우면 DB가 이 행도 지운다. */
@Entity
@Table(name = "saved_combination_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SavedCombinationItem extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "saved_combination_id", nullable = false)
    private SavedCombination savedCombination;

    @Column(nullable = false)
    private Long wishlistItemId;

    /** 저장할 때의 추가 할인 예상가. 지금 금액은 볼 때마다 다시 계산하므로 보여 주는 데 쓰지 않는다. */
    @Column(nullable = false)
    private int savedExpectedPrice;

    SavedCombinationItem(
            SavedCombination savedCombination, Long wishlistItemId, int savedExpectedPrice) {
        this.savedCombination = savedCombination;
        this.wishlistItemId = wishlistItemId;
        this.savedExpectedPrice = savedExpectedPrice;
    }

    void changeSavedExpectedPrice(int savedExpectedPrice) {
        this.savedExpectedPrice = savedExpectedPrice;
    }
}
