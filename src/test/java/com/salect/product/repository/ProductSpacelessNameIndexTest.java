package com.salect.product.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.salect.support.ServiceDbTest;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.jpa.repository.Query;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** 상품이 많아도 공백과 _를 뺀 이름을 인덱스로 찾는지 실제 실행 계획으로 확인한다. */
@ServiceDbTest
class ProductSpacelessNameIndexTest {

    private static final String INDEX = "idx_products_brand_spaceless_name";

    @Autowired private NamedParameterJdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.getJdbcOperations()
                .execute(
                        "insert into products (brand, name, created_at, updated_at)"
                                + " select case when n % 2 = 0 then '브랜드' end, '상품 ' || n, now(), now()"
                                + " from generate_series(1, 20000) n");
        jdbc.getJdbcOperations().execute("analyze products");
    }

    @ParameterizedTest
    @ValueSource(strings = {"findAllByIdOrSpacelessName", "insertAllIfAbsent"})
    @DisplayName("같은 상품을 찾는 쿼리는 브랜드가 있든 없든 products를 처음부터 끝까지 읽지 않는다")
    void sameProductQuery_usesIndex(String method) {
        String plan = explain(method);

        assertThat(plan).contains(INDEX).doesNotContain("Seq Scan on products");
    }

    private String explain(String method) {
        String sql =
                Arrays.stream(ProductRepository.class.getMethods())
                        .filter(candidate -> candidate.getName().equals(method))
                        .findFirst()
                        .orElseThrow()
                        .getAnnotation(Query.class)
                        .value()
                        .replace(":now", "now()");
        List<String> lines =
                jdbc.queryForList(
                        "explain " + sql,
                        Map.of(
                                "ids", "{1,2}",
                                "brands", "{브랜드,NULL}",
                                "names", "{상품_10,상품_11}",
                                "priceGroupKeys", "{NULL,NULL}"),
                        String.class);
        return String.join("\n", lines);
    }
}
