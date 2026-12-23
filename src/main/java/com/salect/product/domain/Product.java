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

/** 모든 회원이 함께 쓰는 상품. 브랜드와 상품명이 같으면 같은 상품이고, 브랜드를 모르면 null이다. */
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

    /** 값이 같은 상품끼리 가격 기록을 함께 쓴다. null이면 이 상품의 기록만 쓴다. */
    private String priceGroupKey;
}
