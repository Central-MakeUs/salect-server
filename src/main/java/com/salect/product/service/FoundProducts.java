package com.salect.product.service;

import com.salect.product.domain.Product;
import java.util.List;

/** 요청한 순서대로의 상품들과, 그중 없어서 새로 만든 상품의 수. */
public record FoundProducts(List<Product> products, int createdCount) {}
