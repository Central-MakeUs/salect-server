package com.salect.wishlist.service;

import com.salect.product.domain.LatestPrice;
import com.salect.product.domain.Product;
import com.salect.product.service.PriceCheck;
import com.salect.product.service.ProductCandidate;
import com.salect.product.service.TruncatedProduct;
import com.salect.product.service.UsualPrices;
import com.salect.wishlist.domain.CategorySource;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.domain.SourcedCategory;
import java.util.Map;

/** 캡처한 이름마다 찾은 공용 상품과, 캡처한 가격을 견줄 보통 가격, 따라갈 최근 가격, 읽지 못한 분류를 채울 분류. */
record CapturedProducts(
        Map<ProductCandidate, Product> fullNames,
        Map<ProductCandidate, TruncatedProduct> truncatedNames,
        UsualPrices usualPrices,
        Map<Long, LatestPrice> latestPrices,
        CategoryGuesses categoryGuesses) {

    Product fullName(Capture capture) {
        return fullNames.get(capture.candidate());
    }

    TruncatedProduct truncatedName(ProductCandidate name) {
        return truncatedNames.get(name);
    }

    /** 아직 본 가격이 없으면 null이다. */
    LatestPrice latestPrice(Product product) {
        return latestPrices.get(product.getId());
    }

    PriceCheck check(Capture capture, Product product) {
        return usualPrices.check(product.getId(), capture.salePrice());
    }

    /** 앱이 읽은 분류가 있으면 그 분류고, 없으면(ETC) 채운 분류다. */
    SourcedCategory category(Capture capture, Product product) {
        return capture.category() == ProductCategory.ETC
                ? new SourcedCategory(guessCategory(product), CategorySource.GUESSED)
                : new SourcedCategory(capture.category(), CategorySource.CAPTURED);
    }

    ProductCategory guessCategory(Product product) {
        return categoryGuesses.guess(product);
    }
}
