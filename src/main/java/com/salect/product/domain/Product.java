package com.salect.product.domain;

import com.salect.global.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 모든 회원이 함께 쓰는 상품. 브랜드와 상품명이 같으면 같은 상품이고, 브랜드를 모르면 null이다. 이름이 잘린 행에는 가격을 기록하지 않는다. */
@Entity
@Table(name = "products")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Product extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String brand;

    @Column(nullable = false)
    private String name;

    /** 값이 같은 상품끼리 가격 기록을 함께 쓴다. null이면 이 상품의 기록만 쓴다. 이름이 잘린 상품은 색만 다른 상품들의 값을 빌린다. */
    private String priceGroupKey;

    /** 이름 끝이 "..."으로 잘려 어느 상품인지 모르는 행인지. */
    public boolean isNameTruncated() {
        return TruncatedName.isTruncated(name);
    }
}
