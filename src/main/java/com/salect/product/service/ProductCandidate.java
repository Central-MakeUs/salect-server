package com.salect.product.service;

import com.salect.product.domain.Product;
import com.salect.product.domain.TruncatedName;
import java.util.Comparator;

/** 캡처에서 읽은 상품. 브랜드와 상품명은 정리한 값이고, 브랜드는 없을 수 있다(null). */
public record ProductCandidate(String brand, String name) {

    /** 여러 회원이 같은 상품들을 동시에 담아도 서로 기다리지 않도록 상품 행은 항상 이 순서로 넣고 잠근다. */
    static final Comparator<ProductCandidate> LOCK_ORDER =
            Comparator.comparing(
                            ProductCandidate::brand,
                            Comparator.nullsFirst(Comparator.naturalOrder()))
                    .thenComparing(ProductCandidate::name);

    public static ProductCandidate of(Product product) {
        return new ProductCandidate(product.getBrand(), product.getName());
    }

    public boolean isTruncated() {
        return TruncatedName.isTruncated(name);
    }

    /** 잘린 이름 둘이 같거나, 한 상품에서 다른 길이로 잘린 것일 수 있는지. */
    public boolean isSimilar(ProductCandidate truncated) {
        String prefix = TruncatedName.prefixOf(name);
        String otherPrefix = TruncatedName.prefixOf(truncated.name);
        return equals(truncated)
                || (brand != null
                        && brand.equals(truncated.brand)
                        && (prefix.startsWith(otherPrefix) || otherPrefix.startsWith(prefix)));
    }

    /** 이 잘린 이름이 그 상품의 전체 이름에서 잘린 것일 수 있는지. 브랜드를 모르면 알 수 없어 false다. */
    public boolean isCutFrom(Product product) {
        return isCutFrom(of(product));
    }

    public boolean isCutFrom(ProductCandidate fullName) {
        return brand != null
                && brand.equals(fullName.brand)
                && fullName.name.startsWith(TruncatedName.prefixOf(name))
                && !fullName.isTruncated();
    }
}
