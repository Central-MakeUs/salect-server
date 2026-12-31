package com.salect.purchase.domain;

import com.salect.global.common.entity.BaseTimeEntity;
import jakarta.persistence.Embedded;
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

/** 구매하러 간 조합에 든 상품 하나. 위시리스트에서 상품을 지우면 DB가 상품 번호만 비운다. */
@Entity
@Table(name = "purchase_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseItem extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_id", nullable = false)
    private Purchase purchase;

    @Embedded private PlannedItem planned;

    PurchaseItem(Purchase purchase, PlannedItem planned) {
        this.purchase = purchase;
        this.planned = planned;
    }

    void change(PlannedItem planned) {
        this.planned = planned;
    }
}
