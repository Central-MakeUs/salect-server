package com.salect.product.service;

import com.salect.product.domain.ColorRule;
import com.salect.product.domain.Product;
import com.salect.product.domain.ProductText;
import com.salect.product.domain.TruncatedName;
import java.util.Comparator;

/**
 * 캡처에서 읽은 상품. 브랜드와 상품명은 정리한 값이고, 브랜드는 없을 수 있다(null). 띄어쓰기가 달라도 같은 상품일 수 있으므로, 같은 상품인지는 equals가 아니라
 * {@link #isSameAs}나 {@link #identity()}로 본다.
 */
public record ProductCandidate(String brand, String name) {

    /** 여러 회원이 같은 상품들을 동시에 담아도 서로 기다리지 않도록 상품은 항상 이 순서로 넣는다. */
    static final Comparator<ProductCandidate> LOCK_ORDER =
            Comparator.comparing(
                            ProductCandidate::brand,
                            Comparator.nullsFirst(Comparator.naturalOrder()))
                    .thenComparing(ProductCandidate::name);

    /** 이미 있는 상품 행을 잠그는 순서. 이름은 바뀔 수 있어 번호로 줄을 세운다. */
    static final Comparator<Product> PRODUCT_LOCK_ORDER = Comparator.comparing(Product::getId);

    public static ProductCandidate of(Product product) {
        return new ProductCandidate(product.getBrand(), product.getName());
    }

    public ProductIdentity identity() {
        String spaceless = ProductText.removeSpacing(name);
        // "_"와 "__"처럼 남는 글자가 없는 이름은 그대로 비교한다
        return new ProductIdentity(brand, spaceless.isEmpty() ? name : spaceless, isTruncated());
    }

    public boolean isSameAs(ProductCandidate other) {
        // 대부분 여기서 갈리므로 identity를 만들지 않는다
        return ProductText.startsWithIgnoringSpacing(name, other.name)
                && identity().equals(other.identity());
    }

    public boolean isTruncated() {
        return TruncatedName.isTruncated(name);
    }

    /** 이 이름으로 담으면 그 상품의 이름이 바뀌는지. 저장된 이름에서는 안 잡히는 색이 이 이름에서는 잡힐 때다. 둘은 같은 상품이어야 한다. */
    public boolean renames(Product product) {
        return !name.equals(product.getName()) && hasColor() && !of(product).hasColor();
    }

    /** 이름에서 색이 잡히는지. 잘린 이름은 색까지 잘렸을 수 있어 보지 않는다. */
    public boolean hasColor() {
        return !isTruncated() && ColorRule.split(name).colorName() != null;
    }

    /** 잘린 이름 둘이 같거나, 한 상품에서 다른 길이로 잘린 것일 수 있는지. */
    public boolean isSimilar(ProductCandidate truncated) {
        String prefix = TruncatedName.prefixOf(name);
        String otherPrefix = TruncatedName.prefixOf(truncated.name);
        return isSameAs(truncated)
                || (brand != null
                        && brand.equals(truncated.brand)
                        && (ProductText.startsWithIgnoringSpacing(prefix, otherPrefix)
                                || ProductText.startsWithIgnoringSpacing(otherPrefix, prefix)));
    }

    /** 이 잘린 이름이 그 상품의 전체 이름에서 잘린 것일 수 있는지. 브랜드를 모르면 알 수 없어 false다. */
    public boolean isCutFrom(Product product) {
        return isCutFrom(of(product));
    }

    public boolean isCutFrom(ProductCandidate fullName) {
        return brand != null
                && brand.equals(fullName.brand)
                && ProductText.startsWithIgnoringSpacing(
                        fullName.name, TruncatedName.prefixOf(name))
                && !fullName.isTruncated();
    }
}
