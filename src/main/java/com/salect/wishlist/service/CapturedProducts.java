package com.salect.wishlist.service;

import com.salect.product.domain.Product;
import com.salect.product.service.PriceCheck;
import com.salect.product.service.ProductCandidate;
import com.salect.product.service.TruncatedProduct;
import com.salect.product.service.UsualPrices;
import java.util.Map;

/** 캡처한 이름마다 찾은 공용 상품과, 캡처한 가격을 견줄 보통 가격. */
record CapturedProducts(
        Map<ProductCandidate, Product> fullNames,
        Map<ProductCandidate, TruncatedProduct> truncatedNames,
        UsualPrices usualPrices) {

    Product fullName(Capture capture) {
        return fullNames.get(capture.candidate());
    }

    TruncatedProduct truncatedName(ProductCandidate name) {
        return truncatedNames.get(name);
    }

    PriceCheck check(Capture capture, Product product) {
        return usualPrices.check(product.getId(), capture.salePrice());
    }
}
