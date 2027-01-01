package com.salect.product.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.product.domain.PriceReliability;
import com.salect.support.MutableClock;
import com.salect.support.ServiceDbTest;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 상품을 만들지 않고 비교한 결과가, 상품을 만들어 담았을 때와 같은지 실제 PostgreSQL에서 확인한다. */
@ServiceDbTest
@Import(ProductPriceHistoryKeyTest.Services.class)
class ProductPriceHistoryKeyTest {

    private static final Instant NOW = Instant.parse("2026-12-23T03:00:00Z");
    private static final ProductCandidate NAVY = new ProductCandidate("브랜드", "니트 네이비");

    @Autowired private ProductService productService;
    @Autowired private PriceHistoryService priceHistoryService;
    @Autowired private MutableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void setUp() {
        clock.set(NOW);
    }

    @Test
    @DisplayName("처음 보는 상품은 색만 다른 상품의 가격 기록과 비교하고, 상품을 만들지 않는다")
    void compare_unseenColor_usesGroupRecords() {
        Long black = create(new ProductCandidate("브랜드", "니트 블랙"));
        record(black, 50_000, "2026-12-20");
        record(black, 60_000, "2026-12-21");

        PriceComparison comparison = compareWithoutCreating(NAVY);

        assertThat(comparison.discountRate()).isEqualTo(20);
        assertThat(productCount()).isEqualTo(1);
        CurrentPrice created = new CurrentPrice(create(NAVY), 40_000, NOW);
        assertThat(priceHistoryService.compareAll(List.of(created))).containsExactly(comparison);
    }

    @Test
    @DisplayName("이미 있는 상품은 자기 기록과 색만 다른 상품의 기록을 함께 비교한다")
    void compare_existingProduct_usesOwnAndGroupRecords() {
        record(create(NAVY), 50_000, "2026-12-20");
        record(create(new ProductCandidate("브랜드", "니트 블랙")), 60_000, "2026-12-21");

        assertThat(compareWithoutCreating(NAVY).recordCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("묶음 값이 비어 있는 상품은 담을 때 채워질 값으로 비교하고, 비교하면서 채우지는 않는다")
    void compare_emptyGroupKey_usesComputedKey() {
        Long navy = create(NAVY);
        record(navy, 50_000, "2026-12-20");
        record(create(new ProductCandidate("브랜드", "니트 블랙")), 60_000, "2026-12-21");
        jdbc.update("update products set price_group_key = null where id = ?", navy);

        assertThat(compareWithoutCreating(NAVY).recordCount()).isEqualTo(2);
        assertThat(
                        jdbc.queryForObject(
                                "select price_group_key from products where id = ?",
                                String.class,
                                navy))
                .isNull();
    }

    @Test
    @DisplayName("이미 저장된 묶음 값이 지금 규칙과 달라도 저장된 값을 쓴다")
    void compare_storedGroupKey_isKept() {
        Long navy = create(NAVY);
        record(create(new ProductCandidate("브랜드", "니트 블랙")), 60_000, "2026-12-21");
        jdbc.update("update products set price_group_key = 'other' where id = ?", navy);

        assertThat(compareWithoutCreating(NAVY).recordCount()).isZero();
    }

    @Test
    @DisplayName("담으면 이름이 바뀔 상품은 바뀐 뒤와 같은 가격 기록과 비교한다")
    void compare_productToBeRenamed_usesNewGroup() {
        record(create(new ProductCandidate("브랜드", "팬츠블랙")), 50_000, "2026-12-20");
        record(create(new ProductCandidate("브랜드", "팬츠 네이비")), 60_000, "2026-12-21");
        ProductCandidate colored = new ProductCandidate("브랜드", "팬츠_블랙");

        PriceComparison comparison = compareWithoutCreating(colored);

        assertThat(comparison.recordCount()).isEqualTo(2);
        CurrentPrice created = new CurrentPrice(create(colored), 40_000, NOW);
        assertThat(priceHistoryService.compareAll(List.of(created))).containsExactly(comparison);
    }

    @Test
    @DisplayName("브랜드를 모르면 이름이 같은 상품의 기록만 쓰고, 그 상품이 없으면 기록이 부족하다")
    void compare_withoutBrand_usesOwnRecordsOnly() {
        ProductCandidate unknownBrand = new ProductCandidate(null, "니트 네이비");
        record(create(NAVY), 50_000, "2026-12-20");
        assertThat(compareWithoutCreating(unknownBrand))
                .isEqualTo(
                        new PriceComparison(
                                PriceReliability.INSUFFICIENT, 0, null, null, null, null, null));

        Long own = create(unknownBrand);
        record(own, 50_000, "2026-12-20");
        record(own, 60_000, "2026-12-21");

        assertThat(compareWithoutCreating(unknownBrand).recordCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("상품이 100개여도 조회는 상품과 가격 기록을 합쳐 두 번이고, 보낸 순서대로 돌려준다")
    void compare_manyProducts_queriesTwice() {
        record(create(new ProductCandidate("브랜드", "상품 99")), 50_000, "2026-12-20");
        List<ProductCandidate> candidates =
                IntStream.range(0, 100)
                        .mapToObj(i -> new ProductCandidate("브랜드", "상품 " + i))
                        .toList();
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        List<PriceComparison> comparisons = compareAllWithoutCreating(candidates);

        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
        assertThat(comparisons)
                .extracting(PriceComparison::recordCount)
                .startsWith(0, 0)
                .endsWith(0, 1)
                .hasSize(100);
    }

    @Test
    @DisplayName("잘린 이름은 맞는 상품이 하나면 그 상품의 기록과 비교하고, 아무것도 만들지 않는다")
    void compare_truncatedWithOneMatch_usesItsRecords() {
        Long match = create(new ProductCandidate("브랜드", "레더 자켓 블랙"));
        record(match, 50_000, "2026-12-20");
        record(match, 60_000, "2026-12-21");
        record(create(new ProductCandidate("다른 브랜드", "레더 자켓")), 10_000, "2026-12-21");

        PriceComparison comparison = compareWithoutCreating(new ProductCandidate("브랜드", "레더 자..."));

        assertThat(comparison.lowestPrice()).isEqualTo(50_000);
        assertThat(productCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("잘린 이름에 맞는 상품이 여럿이면 색만 다를 때만 그 상품들의 기록과 비교한다")
    void compare_truncatedWithSeveralMatches_usesGroupOnlyWhenColorDiffers() {
        ProductCandidate truncated = new ProductCandidate("브랜드", "레더 자...");
        record(create(new ProductCandidate("브랜드", "레더 자켓 블랙")), 50_000, "2026-12-20");
        record(create(new ProductCandidate("브랜드", "레더 자켓 화이트")), 60_000, "2026-12-21");
        assertThat(compareWithoutCreating(truncated).recordCount()).isEqualTo(2);

        create(new ProductCandidate("브랜드", "레더 자수 셔츠"));

        assertThat(compareWithoutCreating(truncated).recordCount()).isZero();
        assertThat(compareWithoutCreating(new ProductCandidate(null, "레더 자...")).recordCount())
                .isZero();
    }

    @Test
    @DisplayName("잘린 이름이 섞여 있으면 개수와 관계없이 조회가 한 번만 는다")
    void compare_manyTruncatedNames_queriesOnceMore() {
        record(create(new ProductCandidate("브랜드", "상품 99번")), 50_000, "2026-12-20");
        List<ProductCandidate> candidates =
                IntStream.range(0, 100)
                        .mapToObj(
                                i ->
                                        new ProductCandidate(
                                                "브랜드", "상품 " + i + (i % 2 == 0 ? "번" : "번...")))
                        .toList();
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        List<PriceComparison> comparisons = compareAllWithoutCreating(candidates);

        assertThat(statistics.getPrepareStatementCount()).isEqualTo(3);
        assertThat(comparisons).extracting(PriceComparison::recordCount).endsWith(0, 1);
    }

    private PriceComparison compareWithoutCreating(ProductCandidate candidate) {
        return compareAllWithoutCreating(List.of(candidate)).getFirst();
    }

    /** 판매가는 모두 40,000원이다. */
    private List<PriceComparison> compareAllWithoutCreating(List<ProductCandidate> candidates) {
        return priceHistoryService.compareAll(
                productService.findPriceHistoryKeys(candidates, Set.copyOf(candidates)).stream()
                        .map(key -> new CurrentPrice(key, 40_000, NOW))
                        .toList());
    }

    private Long create(ProductCandidate candidate) {
        return productService.findOrCreate(List.of(candidate)).products().getFirst().getId();
    }

    private void record(Long productId, int salePrice, String capturedOn) {
        jdbc.update(
                "insert into price_records (id, product_id, sale_price, source, captured_on)"
                        + " values (gen_random_uuid(), ?, ?, 'USER_CAPTURE', ?::date)",
                productId,
                salePrice,
                capturedOn);
    }

    private Integer productCount() {
        return jdbc.queryForObject("select count(*) from products", Integer.class);
    }

    @ComponentScan(basePackageClasses = ProductService.class)
    static class Services {}
}
