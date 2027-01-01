package com.salect.product.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.product.domain.Product;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 공백과 밑줄만 다른 이름을 같은 공용 상품으로 찾는지 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(ProductSpacingTest.Services.class)
class ProductSpacingTest {

    @Autowired private ProductService productService;
    @Autowired private TruncatedProductService truncatedProductService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        clock.set(Instant.parse("2026-12-23T03:00:00Z"));
    }

    @Test
    @DisplayName("이름이 똑같은 상품이 없으면 공백과 밑줄만 다른 상품을 쓰고, 새로 만들지 않는다")
    void findOrCreate_spacingDiffers_usesExisting() {
        insert("브랜드", "울 니트_블랙");

        FoundProducts found = findOrCreate("울니트 블랙", "울_니트블랙", "울 니트_블랙");

        assertThat(found.products()).extracting(Product::getName).containsOnly("울 니트_블랙");
        assertThat(found.createdCount()).isZero();
        assertThat(names()).containsExactly("울 니트_블랙");
    }

    @Test
    @DisplayName("새 상품이 한 번에 여러 띄어쓰기로 오면 먼저 온 표기로 하나만 만든다")
    void findOrCreate_newNamesDifferInSpacing_createsFirstSpelling() {
        FoundProducts found = findOrCreate("울니트 블랙", "면 니트", "울 니트 블랙");

        assertThat(found.products())
                .extracting(Product::getName)
                .containsExactly("울니트 블랙", "면 니트", "울니트 블랙");
        assertThat(found.createdCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("이미 따로 있는 상품은 똑같은 이름을 먼저 쓰고, 없으면 번호가 가장 작은 것을 쓴다")
    void findOrCreate_severalExisting_prefersExactThenSmallestId() {
        insert("브랜드", "울 니트 블랙");
        insert("브랜드", "울니트 블랙");

        assertThat(findOrCreate("울니트 블랙", "울니트블랙", "울 니트 블랙").products())
                .extracting(Product::getName)
                .containsExactly("울니트 블랙", "울 니트 블랙", "울 니트 블랙");
        assertThat(names()).hasSize(2);
    }

    @Test
    @DisplayName("브랜드나 영문 대소문자, 다른 기호가 다르면 다른 상품이다")
    void findOrCreate_otherDifference_createsNew() {
        insert("브랜드", "울 Knit");
        insert("다른 브랜드", "면 니트");
        insert(null, "면 니트");

        FoundProducts found = findOrCreate("울KNIT", "울-Knit", "면니트");

        assertThat(found.createdCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("브랜드를 모르는 상품끼리도 공백과 밑줄만 다르면 같은 상품이다")
    void findOrCreate_withoutBrand_usesExisting() {
        insert(null, "면 니트");

        assertThat(
                        productService
                                .findOrCreate(List.of(new ProductCandidate(null, "면_니트")))
                                .products())
                .extracting(Product::getName)
                .containsExactly("면 니트");
    }

    @Test
    @DisplayName("공백과 밑줄을 빼면 남는 글자가 없는 이름은 똑같을 때만 같은 상품이다")
    void findOrCreate_onlyUnderscores_comparesWholeName() {
        insert("브랜드", "_");

        assertThat(findOrCreate("__", "_", "_ _").products())
                .extracting(Product::getName)
                .containsExactly("__", "_", "_ _");
    }

    @Test
    @DisplayName("말줄임표 뒤에 밑줄이 있는 전체 이름과 잘린 이름은 서로 다른 상품이다")
    void findOrCreate_fullNameLooksTruncated_isNotMixed() {
        insert("브랜드", "울 니트...");
        insert("브랜드", "면 니트..._");

        assertThat(findOrCreate("울 니트..._").products())
                .extracting(Product::getName)
                .containsExactly("울 니트..._");
        ProductCandidate truncated = new ProductCandidate("브랜드", "면 니트...");
        assertThat(
                        truncatedProductService
                                .findOrCreate(List.of(truncated), (candidate, isMatched) -> true)
                                .get(truncated)
                                .truncated()
                                .getName())
                .isEqualTo("면 니트...");
    }

    @Test
    @DisplayName("묶음 키는 보낸 이름이 아니라 상품의 이름으로 채운다")
    void findOrCreate_emptyKey_isFilledByProductName() {
        insert("브랜드", "울 니트 블랙");

        findOrCreate("울니트블랙");

        assertThat(jdbc.queryForList("select price_group_key from products", String.class))
                .containsExactly("브랜드\n울니트");
    }

    @Test
    @DisplayName("만들지 않고 비교할 때도 띄어쓰기만 다른 상품과 그 이름의 묶음 키를 쓴다")
    void findPriceHistoryKeys_spacingDiffers_usesExisting() {
        insert("브랜드", "울 니트 블랙");
        Long id = jdbc.queryForObject("select id from products", Long.class);

        assertThat(findPriceHistoryKeys(List.of(new ProductCandidate("브랜드", "울니트블랙"))))
                .containsExactly(new PriceHistoryKey(id, "브랜드\n울니트"));
    }

    @Test
    @DisplayName("잘린 이름의 상품도 공백과 밑줄만 다르면 하나만 만들고, 이미 있으면 그것을 쓴다")
    void findOrCreateTruncated_spacingDiffers_isOneProduct() {
        ProductCandidate first = new ProductCandidate("브랜드", "울 니트 -챠...");
        ProductCandidate second = new ProductCandidate("브랜드", "울 니트 - 챠...");

        Map<ProductCandidate, TruncatedProduct> found =
                truncatedProductService.findOrCreate(
                        List.of(first, second), (candidate, isMatched) -> true);

        assertThat(found.get(first).truncated().getName()).isEqualTo("울 니트 -챠...");
        assertThat(found.get(second).truncated().getName()).isEqualTo("울 니트 -챠...");
        assertThat(findTruncated("울_니트-챠...").truncated().getName()).isEqualTo("울 니트 -챠...");
        assertThat(names()).hasSize(1);
    }

    @Test
    @DisplayName("잘린 이름에 맞는 상품이 띄어쓰기만 다른 둘이면 한 상품으로 세어 번호가 작은 것으로 잇는다")
    void findOrCreateTruncated_matchesDifferInSpacing_countsOnce() {
        insert("브랜드", "울 니트 블랙");
        insert("브랜드", "울니트 블랙");

        assertThat(findTruncated("울니트...").matched().getName()).isEqualTo("울 니트 블랙");

        insert("브랜드", "울 니트 셔츠");

        assertThat(findTruncated("울니트...").matched()).isNull();
    }

    @Test
    @DisplayName("저장된 이름에서 안 잡히는 색이 보낸 이름에서 잡히면 상품의 이름과 묶음 키를 바꾼다")
    void findOrCreate_onlySentNameHasColor_renamesProduct() {
        insert("브랜드", "팬츠블랙");
        insert(null, "팬츠블랙");
        findOrCreate("팬츠블랙");
        assertThat(keys()).containsExactly("브랜드\n팬츠블랙", null);

        FoundProducts found =
                productService.findOrCreate(
                        List.of(
                                new ProductCandidate("브랜드", "팬츠_블랙"),
                                new ProductCandidate(null, "팬츠_블랙")));

        assertThat(found.createdCount()).isZero();
        assertThat(found.products()).extracting(Product::getName).containsOnly("팬츠_블랙");
        assertThat(names()).containsExactly("팬츠_블랙", "팬츠_블랙");
        assertThat(keys()).containsExactly("브랜드\n팬츠", null);
    }

    @Test
    @DisplayName("저장된 이름에서 색이 잡히면 다른 표기로 바꾸지 않고, 둘 다 안 잡혀도 바꾸지 않는다")
    void findOrCreate_storedNameHasColorOrNeitherHas_keepsName() {
        insert("브랜드", "팬츠_블랙");
        insert("브랜드", "울 니트");

        findOrCreate("팬츠 블랙", "팬츠블랙", "울니트");

        assertThat(names()).containsExactly("팬츠_블랙", "울 니트");
    }

    @Test
    @DisplayName("한 번에 여러 표기로 와도 먼저 온, 색이 잡히는 표기로 끝난다")
    void findOrCreate_severalSpellings_endsWithColoredOne() {
        insert("브랜드", "셔츠블랙");

        FoundProducts found = findOrCreate("팬츠블랙", "팬츠_블랙", "팬츠 블랙", "셔츠블랙", "셔츠_블랙", "셔츠 블랙");

        assertThat(found.createdCount()).isEqualTo(1);
        assertThat(found.products())
                .extracting(Product::getName)
                .containsExactly("팬츠_블랙", "팬츠_블랙", "팬츠_블랙", "셔츠_블랙", "셔츠_블랙", "셔츠_블랙");
        assertThat(names()).containsExactly("셔츠_블랙", "팬츠_블랙");
    }

    @Test
    @DisplayName("보낸 이름과 똑같은 상품이 따로 있으면 그 상품을 쓰고 다른 상품의 이름은 두어 둔다")
    void findOrCreate_exactProductExists_keepsOtherName() {
        insert("브랜드", "팬츠블랙");
        insert("브랜드", "팬츠_블랙");

        assertThat(findOrCreate("팬츠_블랙").products())
                .extracting(Product::getName)
                .containsExactly("팬츠_블랙");
        assertThat(names()).containsExactly("팬츠블랙", "팬츠_블랙");
    }

    @Test
    @DisplayName("잘린 이름은 표기가 달라도 상품의 이름을 바꾸지 않고, 여럿이면 먼저 온 표기를 쓴다")
    void findOrCreateTruncated_neverRenames() {
        insert("브랜드", "팬츠블랙 롱");

        assertThat(findTruncated("팬츠_블랙...").matched().getName()).isEqualTo("팬츠블랙 롱");
        truncatedProductService.findOrCreate(
                List.of(
                        new ProductCandidate("브랜드", "셔츠블랙..."),
                        new ProductCandidate("브랜드", "셔츠_블랙...")),
                (candidate, isMatched) -> true);

        assertThat(names()).containsExactly("팬츠블랙 롱", "셔츠블랙...");
    }

    @Test
    @DisplayName("비교만 할 때는 이름을 바꾸지 않고, 담으면 바뀔 묶음 키를 돌려준다")
    void findPriceHistoryKeys_onlySentNameHasColor_returnsNewKey() {
        findOrCreate("팬츠블랙");
        Long id = jdbc.queryForObject("select id from products", Long.class);
        PriceHistoryKey renamed = new PriceHistoryKey(id, "브랜드\n팬츠");

        assertThat(
                        findPriceHistoryKeys(
                                List.of(
                                        new ProductCandidate("브랜드", "팬츠블랙"),
                                        new ProductCandidate("브랜드", "팬츠_블랙"))))
                .containsExactly(renamed, renamed);
        assertThat(names()).containsExactly("팬츠블랙");
        assertThat(keys()).containsExactly("브랜드\n팬츠블랙");
    }

    private TruncatedProduct findTruncated(String name) {
        ProductCandidate candidate = new ProductCandidate("브랜드", name);
        return truncatedProductService
                .findOrCreate(List.of(candidate), (needed, isMatched) -> !isMatched)
                .get(candidate);
    }

    private List<PriceHistoryKey> findPriceHistoryKeys(List<ProductCandidate> candidates) {
        return productService.findPriceHistoryKeys(candidates, Set.copyOf(candidates));
    }

    private FoundProducts findOrCreate(String... names) {
        return productService.findOrCreate(
                Stream.of(names).map(name -> new ProductCandidate("브랜드", name)).toList());
    }

    private void insert(String brand, String name) {
        jdbc.update(
                "insert into products (brand, name, created_at, updated_at)"
                        + " values (?, ?, now(), now())",
                brand,
                name);
    }

    private List<String> keys() {
        return jdbc.queryForList("select price_group_key from products order by id", String.class);
    }

    private List<String> names() {
        return jdbc.queryForList("select name from products order by id", String.class);
    }

    @ComponentScan(basePackageClasses = ProductService.class)
    static class Services {}
}
