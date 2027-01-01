package com.salect.combination;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.TestcontainersConfiguration;
import com.salect.auth.service.AccessTokenIssuer;
import com.salect.product.domain.PriceGroupKey;
import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** 예시 조합을 HTTP 요청부터 실제 PostgreSQL까지 이어서 확인하고, 같은 상품을 담은 회원의 추천 조합과 비교한다. */
@SpringBootTest(properties = "SAMPLE_COMBINATION_ITEMS=" + SampleCombinationFlowTest.SAMPLES)
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, products, events, category_rules restart identity cascade")
class SampleCombinationFlowTest {

    private static final String PATH = "/api/v1/combinations/sample";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    // 속성 한 줄로 읽히도록 줄을 잇는다
    static final String SAMPLES =
            """
            [{"brand": "예시", "name": "가짜 모자", "category": "ACCESSORY", "salePrice": 12000},\
             {"brand": "예시", "name": "가짜 셔츠", "category": "TOP", "salePrice": 31000, "couponPrice": 29000},\
             {"brand": "예시", "name": "가짜 바지", "category": "PANTS", "salePrice": 42000},\
             {"brand": "예시", "name": "가짜 가방", "category": "BAG", "salePrice": 53000},\
             {"brand": "예시", "name": "가짜 신발", "category": "SHOES", "salePrice": 64000},\
             {"brand": "예시", "name": "가짜 코트", "category": "OUTER", "salePrice": 75000},\
             {"brand": "예시", "name": "가짜 치마", "category": "DRESS_SKIRT", "salePrice": 26000},\
             {"brand": "예시", "name": "가짜 양말", "category": "ACCESSORY", "salePrice": 7000},\
             {"brand": "예시", "name": "가짜 조끼", "category": "TOP", "salePrice": 38000},\
             {"brand": "예시", "name": "가짜 벨트", "category": "ETC", "salePrice": 19000},\
             {"brand": "예시", "name": "가짜 장갑", "category": "ACCESSORY", "salePrice": 23000}]\
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private AccessTokenIssuer accessTokenIssuer;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void setUp() {
        jdbc.update(
                "insert into events (code, name, starts_at, ends_at, created_at, updated_at)"
                        + " values ('sample', '예시 행사', now() - interval '1 day',"
                        + " now() + interval '1 day', now(), now())");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 3, 9, 10, 11, 30, 100})
    @DisplayName("같은 상품을 담고 같은 상품을 고정한 등급 없는 회원(예산 10만 원)의 추천 조합과 금액·쿠폰·상품이 같다")
    void sample_sameProducts_equalsMemberRecommendation(int requestedCount) throws Exception {
        addCoupon("three", 5_000, 3, null);
        addCoupon("expensive", 9_000, null, 90_000);
        // 보낸 상품 0은 처음 보는 색이고, 색만 다른 상품의 가격 기록만 있다
        addPriceRecords("브랜드", "보낸 상품 0 블랙", 90_000, 80_000);
        addPriceRecords("브랜드", "보낸 상품 2", 60_000, 70_000);
        addPriceRecords("예시", "가짜 코트", 150_000, 140_000);
        // 분류를 읽지 못한 상품 7번은 모델 규칙으로, 나머지는 브랜드 규칙으로 채운다
        addRule("MODEL", "상품 7", "SHOES");
        addRule("BRAND", null, "DRESS_SKIRT");
        List<ObjectNode> requested = requested(requestedCount);

        JsonNode sample = read(sample(requested).andExpect(status().isOk()));

        List<JsonNode> all = new ArrayList<>(requested);
        for (JsonNode item : MAPPER.readTree(SAMPLES)) {
            if (all.size() < 10) {
                all.add(item);
            }
        }
        // 보낸 상품 중에는 0번이 가장 싸다. 예시 상품이 섞이지 않으면 고정하지 않는다
        boolean isPinned = requestedCount > 0 && requestedCount < 10;
        JsonNode member = recommendToMember(all, isPinned ? "보낸 상품 0 네이비" : null);
        assertThat(sample.get("status").asString()).isEqualTo("RECOMMENDED");
        for (String field :
                List.of("status", "budget", "isCartCouponAvailable", "isSameForAllKinds")) {
            assertThat(sample.get(field)).as(field).isEqualTo(member.get(field));
        }
        assertThat(comparable(sample)).isEqualTo(comparable(member));
        assertThat(comparable(sample).toString())
                .contains("expectedPrice", "cartCoupon", "couponPrice");
    }

    @Test
    @DisplayName("상품 쿠폰은 아낀 금액에 넣지 않고, 주문 쿠폰의 남는 원은 가장 비싼 상품에서 뺀다")
    void sample_withCoupons_followsMemberAmountRules() throws Exception {
        addCoupon("odd", 1_003, 3, null);
        List<ObjectNode> requested =
                new ArrayList<>(
                        List.of(
                                item("브랜드", "보낸 상품 1", "TOP", 10_000),
                                item("브랜드", "보낸 상품 2", "TOP", 25_000).put("couponPrice", 20_000),
                                item("브랜드", "보낸 상품 3", "TOP", 10_000)));
        // 예시 상품이 섞이지 않게 예산을 넘는 상품으로 10개를 채운다
        for (int i = 0; i < 7; i++) {
            requested.add(item("브랜드", "비싼 상품 " + i, "TOP", 110_000));
        }

        JsonNode maxCount = read(sample(requested)).get("combinations").get(1);

        assertThat(maxCount.get("paymentAmount").asInt()).isEqualTo(38_997);
        assertThat(maxCount.get("savedAmount").asInt()).isEqualTo(1_003);
        assertThat(maxCount.get("items"))
                .extracting(
                        item -> item.get("salePrice").asInt(),
                        item -> item.get("couponPrice").asInt(-1),
                        item -> item.get("expectedPrice").asInt())
                .containsExactly(
                        tuple(10_000, -1, 9_750),
                        tuple(25_000, 20_000, 19_497),
                        tuple(10_000, -1, 9_750));
    }

    @Test
    @DisplayName("더 싼 예시 상품이 많아도 보낸 상품 1개를 세 조합에 모두 넣는다")
    void sample_oneItem_isInAllCombinations() throws Exception {
        assertPinned(0, List.of(item("브랜드", "보낸 상품", "TOP", 30_000)));
    }

    @Test
    @DisplayName("여러 개를 보내면 쿠폰 적용가까지 반영해 가장 싼 1개를 세 조합에 모두 넣는다")
    void sample_severalItems_pinsCheapest() throws Exception {
        assertPinned(
                2,
                List.of(
                        item("브랜드", "비싼 상품", "TOP", 101_000),
                        item("브랜드", "보낸 상품 1", "TOP", 49_900),
                        item("브랜드", "보낸 상품 2", "TOP", 50_000).put("couponPrice", 49_500)));
    }

    @Test
    @DisplayName("가격이 같으면 먼저 보낸 상품을 고정한다")
    void sample_samePrice_pinsFirst() throws Exception {
        assertPinned(
                0,
                List.of(
                        item("브랜드", "보낸 상품 1", "TOP", 60_000),
                        item("브랜드", "보낸 상품 2", "TOP", 60_000)));
    }

    @Test
    @DisplayName("더 싼 상품이 예산을 넘으면 건너뛰고, 행사 쿠폰을 써야 예산에 드는 상품을 고정한다")
    void sample_affordableOnlyWithCoupon_isPinned() throws Exception {
        addCoupon("expensive", 9_000, null, 105_000);

        assertPinned(
                1,
                List.of(
                        item("브랜드", "쿠폰을 못 쓰는 상품", "TOP", 101_000),
                        item("브랜드", "쿠폰을 쓰는 상품", "TOP", 105_000)));
    }

    @Test
    @DisplayName("쿠폰 없이 예산과 가격이 같은 상품도 고정한다")
    void sample_priceEqualToBudget_isPinned() throws Exception {
        assertPinned(0, List.of(item("브랜드", "보낸 상품", "TOP", 100_000)));
    }

    @Test
    @DisplayName("나중에 보낸 상품을 고정해도 조합의 상품은 보낸 순서대로다")
    void sample_laterItemPinned_keepsRequestOrder() throws Exception {
        addPriceRecords("브랜드", "많이 할인한 상품", 90_000, 80_000);
        List<ObjectNode> requested =
                List.of(
                        item("브랜드", "많이 할인한 상품", "TOP", 50_000).put("couponPrice", 40_000),
                        item("브랜드", "고정할 상품", "TOP", 30_000));

        assertPinned(1, requested);
        JsonNode maxDiscount = read(sample(requested)).get("combinations").get(0);
        assertThat(maxDiscount.get("items"))
                .filteredOn(item -> !item.get("isSample").asBoolean())
                .extracting(item -> item.get("requestIndex").asInt())
                .containsExactly(0, 1);
    }

    @Test
    @DisplayName("고정한 상품을 여러 번 보냈으면 마지막 것의 번호와 값을 준다")
    void sample_duplicatePinnedItem_hasLastRequestIndex() throws Exception {
        assertPinned(
                2,
                List.of(
                        item("브랜드", "보낸 상품", "TOP", 30_000),
                        item("브랜드", "비싼 상품", "TOP", 80_000),
                        item("브랜드", "보낸 상품", "TOP", 31_000)));
    }

    @Test
    @DisplayName("보낸 상품이 모두 예산을 넘으면 예시 상품으로만 추천한다")
    void sample_allRequestedTooExpensive_recommendsSamplesOnly() throws Exception {
        JsonNode response = read(sample(List.of(item("브랜드", "비싼 상품", "TOP", 100_001))));

        assertThat(response.get("status").asString()).isEqualTo("RECOMMENDED");
        assertThat(response.get("combinations"))
                .hasSize(3)
                .allSatisfy(
                        combination ->
                                assertThat(combination.get("items"))
                                        .isNotEmpty()
                                        .allMatch(item -> item.get("isSample").asBoolean()));
    }

    @Test
    @DisplayName("보낸 상품과 겹치는 예시 상품은 한 번만 넣고, 보낸 값과 번호를 준다")
    void sample_overlappingAndDuplicate_areMerged() throws Exception {
        List<ObjectNode> requested =
                List.of(
                        item("예시", "가짜 양말", "ACCESSORY", 6_000),
                        item("브랜드", "보낸 상품", "TOP", 90_000),
                        item("브랜드", " 보낸  상품 ", "TOP", 1_000));

        JsonNode maxCount = read(sample(requested)).get("combinations").get(1);

        assertThat(maxCount.get("items"))
                .extracting(
                        item -> item.get("name").asString(),
                        item -> item.get("requestIndex").isNull(),
                        item -> item.get("requestIndex").asInt(-1),
                        item -> item.get("isSample").asBoolean(),
                        item -> item.get("salePrice").asInt())
                .contains(
                        tuple("가짜 양말", false, 0, false, 6_000),
                        tuple("보낸 상품", false, 2, false, 1_000),
                        tuple("가짜 모자", true, -1, true, 12_000));
        assertThat(maxCount.get("items"))
                .extracting(item -> item.get("name").asString())
                .doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("끝의 말줄임 표기만 다른 잘린 이름은 같은 상품이고, 보낸 이름 그대로 돌려준다")
    void sample_truncatedNames_areMergedAndReturnedAsSent() throws Exception {
        List<ObjectNode> requested =
                List.of(
                        item("브랜드", "레더 자…", "TOP", 3_000),
                        item("브랜드", "레더 자...", "TOP", 2_000),
                        item("브랜드", "니트 크…", "TOP", 1_000));

        JsonNode maxCount = read(sample(requested)).get("combinations").get(1);

        assertThat(maxCount.get("items"))
                .extracting(item -> item.get("name").asString())
                .contains("레더 자...", "니트 크…")
                .doesNotContain("레더 자…");
    }

    @Test
    @DisplayName("예산에 드는 상품이 없으면 NO_AFFORDABLE_COMBINATION이고 조합은 비어 있다")
    void sample_allTooExpensive_isNoAffordable() throws Exception {
        List<ObjectNode> expensive =
                IntStream.range(0, 10)
                        .mapToObj(i -> item("브랜드", "비싼 상품 " + i, "TOP", 100_001))
                        .toList();

        sample(expensive)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NO_AFFORDABLE_COMBINATION"))
                .andExpect(jsonPath("$.budget").value(100_000))
                .andExpect(jsonPath("$.combinations").isEmpty());
    }

    @Test
    @DisplayName("처음 보는 상품과 이미 있는 상품을 보내도 DB의 모든 테이블이 그대로다")
    void sample_anyProducts_doesNotChangeDatabase() throws Exception {
        addPriceRecords("브랜드", "보낸 상품 0 블랙", 90_000, 80_000);
        jdbc.update("update products set price_group_key = null");
        recommendToMember(List.of(item("브랜드", "보낸 상품 1", "TOP", 10_000)), null);
        TreeMap<String, String> before = snapshot();
        assertThat(before).containsKeys("products", "price_records", "wishlist_items", "sequences");

        sample(requested(0)).andExpect(status().isOk());
        sample(requested(30)).andExpect(status().isOk());

        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    @DisplayName("분류를 보내지 않으면 회원이 담을 때와 같이 앱이 읽은 분류, 단어, 등록된 규칙 순서로 채워 응답에 준다")
    void sample_withoutCategory_isFilledLikeMember() throws Exception {
        addRule("MODEL", "별빛", "SHOES");
        // 다른 회원의 앱이 가방으로 읽었다
        recommendToMember(List.of(item("브랜드", "별빛 라인", "BAG", 90_000)), null);
        List<ObjectNode> requested =
                List.of(
                        withoutCategory("별빛 라인", 1_000),
                        withoutCategory("별빛 새 라인", 1_100),
                        withoutCategory("구름 니트", 1_200),
                        withoutCategory("구름 라인", 1_300),
                        item("브랜드", "구름 셔츠", "OUTER", 1_400));

        assertThat(categoriesByPrice(read(sample(requested))))
                .containsEntry(1_000, "BAG")
                .containsEntry(1_100, "SHOES")
                .containsEntry(1_200, "TOP")
                .containsEntry(1_300, "ETC")
                .containsEntry(1_400, "OUTER")
                .containsAllEntriesOf(categoriesByPrice(recommendToMember(requested, null)));
    }

    @Test
    @DisplayName("띄어쓰기만 다른 상품이 있으면 그 상품의 이름으로 분류를 채운다")
    void sample_spacingDiffers_isFilledByProductName() throws Exception {
        recommendToMember(List.of(item("브랜드", "구름 링", "ETC", 90_000)), null);
        List<ObjectNode> requested =
                List.of(withoutCategory("구름링", 1_000), withoutCategory("별빛링", 1_100));

        assertThat(categoriesByPrice(read(sample(requested))))
                .containsEntry(1_000, "ACCESSORY")
                .containsEntry(1_100, "ETC")
                .containsAllEntriesOf(categoriesByPrice(recommendToMember(requested, null)));
    }

    @Test
    @DisplayName("담으면 색이 잡히는 이름으로 바뀔 상품은 바뀐 이름으로 분류를 채우고, 상품은 바꾸지 않는다")
    void sample_productToBeRenamed_isFilledByNewName() throws Exception {
        recommendToMember(List.of(item("브랜드", "구름링블랙", "ETC", 90_000)), null);
        List<ObjectNode> requested =
                List.of(withoutCategory("구름링블랙", 1_000), withoutCategory("구름 링_블랙", 1_100));

        Map<Integer, String> categories = categoriesByPrice(read(sample(requested)));

        assertThat(categories).containsEntry(1_100, "ACCESSORY").doesNotContainKey(1_000);
        assertThat(jdbc.queryForList("select name from products", String.class))
                .containsExactly("구름링블랙");
        assertThat(categories)
                .containsAllEntriesOf(categoriesByPrice(recommendToMember(requested, null)));
    }

    @ParameterizedTest
    @CsvSource({
        "구름 링\\n블랙, 구름링블랙, ETC",
        "구름링블랙, 구름 링\\n블랙, ETC",
        "구름 링_블랙, 구름링블랙, ACCESSORY",
        "구름 링_블랙, 구름 링\\n블랙, ACCESSORY"
    })
    @DisplayName("예시 조합도 원문에서 색이 갈린 이름이 하나라도 있을 때만 바뀐 이름으로 본다")
    void sample_sameProductTwice_followsRenameRule(String first, String second, String category)
            throws Exception {
        recommendToMember(List.of(item("브랜드", "구름링블랙", "ETC", 90_000)), null);
        List<ObjectNode> requested =
                List.of(
                        withoutCategory(first.replace("\\n", "\n"), 1_000),
                        withoutCategory(second.replace("\\n", "\n"), 1_100));

        Map<Integer, String> categories = categoriesByPrice(read(sample(requested)));

        assertThat(categories).containsEntry(1_100, category);
        assertThat(categories)
                .containsAllEntriesOf(categoriesByPrice(recommendToMember(requested, null)));
    }

    @Test
    @DisplayName("서버가 정하는 isColorGuessed를 보내면 무시한다")
    void sample_colorGuessedSent_isIgnored() throws Exception {
        ObjectNode requested = withoutCategory("구름 링_블랙", 1_000).put("isColorGuessed", "읽지 않는 값");

        assertThat(categoriesByPrice(read(sample(List.of(requested)))))
                .containsEntry(1_000, "ACCESSORY");
    }

    @Test
    @DisplayName("잘린 이름은 맞는 상품이 하나면 그 상품의 분류로, 아니거나 전체 이름을 함께 보냈으면 잘린 이름으로 채운다")
    void sample_truncatedWithoutCategory_isFilledLikeMember() throws Exception {
        recommendToMember(
                List.of(
                        item("브랜드", "구름 니트 머플러", "ETC", 90_000),
                        item("브랜드", "별빛 니트 라인", "SHOES", 90_000),
                        item("브랜드", "노을 니트 머플러", "ETC", 90_000),
                        item("브랜드", "노을 니트 모자", "ETC", 90_000),
                        item("브랜드", "바다 니트 머플러", "ETC", 90_000)),
                null);
        List<ObjectNode> requested =
                List.of(
                        withoutCategory("구름 니트...", 1_000),
                        withoutCategory("별빛 니트…", 1_100),
                        withoutCategory("노을 니트...", 1_200),
                        withoutCategory("바다 니트...", 1_300),
                        withoutCategory("바다 니트 머플러", 1_400),
                        withoutCategory("새벽 니트...", 1_500),
                        withoutCategory("새벽 니트 머플러", 1_600));

        assertThat(categoriesByPrice(read(sample(requested))))
                .containsEntry(1_000, "ACCESSORY")
                .containsEntry(1_100, "SHOES")
                .containsEntry(1_200, "TOP")
                .containsEntry(1_300, "TOP")
                .containsEntry(1_400, "ACCESSORY")
                .containsEntry(1_500, "TOP")
                .containsEntry(1_600, "ACCESSORY")
                .containsAllEntriesOf(categoriesByPrice(recommendToMember(requested, null)));
    }

    @Test
    @DisplayName("분류를 채우는 조회 수는 상품 수와 관계없이 같고, 분류를 모두 보냈으면 조회하지 않는다")
    void sample_withoutCategory_hasConstantStatements() throws Exception {
        recommendToMember(numbered(100, "보낸 상품 %d번", "ETC"), null);

        assertThat(countStatements(numbered(10, "보낸 상품 %d번", "TOP"))).isEqualTo(3);
        assertThat(countStatements(numbered(10, "보낸 상품 %d번", "ETC"))).isEqualTo(6);
        assertThat(countStatements(numbered(100, "보낸 상품 %d번", "ETC"))).isEqualTo(6);
        assertThat(countStatements(numbered(10, "보낸 상품 %d...", "ETC"))).isEqualTo(6);
        assertThat(countStatements(numbered(100, "보낸 상품 %d...", "ETC"))).isEqualTo(6);
    }

    @Test
    @DisplayName("상품과 가격 기록이 쌓여 있어도 100개를 1초 안에 계산하고, 조회 수는 상품 수와 관계없이 5번이다")
    void sample_hundredItems_isFast() throws Exception {
        for (int i = 1; i <= 50; i++) {
            addCoupon("coupon-" + i, 100 * i, i % 25 + 1, null);
        }
        for (int i = 0; i < 100; i++) {
            addPriceRecords("브랜드", "보낸 상품 " + i + " 블랙", 90_000 + i, 80_000 + i, 70_000 + i);
        }
        sample(requested(1)).andExpect(status().isOk());
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        Instant start = Instant.now();
        sample(requested(100))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECOMMENDED"));
        Duration elapsed = Duration.between(start, Instant.now());

        assertThat(elapsed).isLessThan(Duration.ofSeconds(1));
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(5);
        statistics.setStatisticsEnabled(false);
    }

    @Test
    @DisplayName("요청이 성공하든 실패하든 상품 이름을 로그에 남기지 않는다")
    void sample_anyResult_doesNotLogProductName(CapturedOutput output) throws Exception {
        sample(List.of(item("비밀브랜드", "비밀상품", "TOP", 10_000))).andExpect(status().isOk());
        sample(List.of(item("비밀브랜드", "비밀상품", "TOP", 0))).andExpect(status().isBadRequest());
        sample(List.of(item("비밀브랜드", "비밀상품", "비밀분류", 1))).andExpect(status().isBadRequest());

        sample(Collections.nCopies(101, item("비밀브랜드", "비밀상품", "TOP", 10_000)))
                .andExpect(status().isBadRequest());

        assertThat(output.getAll()).doesNotContain("비밀");
    }

    @Test
    @DisplayName("Swagger에 토큰이 필요 없는 API로 나오고, null일 수 있는 값이 표시된다")
    void sample_documented() throws Exception {
        String operation = "$.paths['" + PATH + "'].post";
        String schemas = "$.components.schemas.";
        ResultActions docs = mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());

        docs.andExpect(jsonPath(operation + ".operationId").value("calculateSampleCombinations"))
                .andExpect(jsonPath(operation + ".security").isEmpty())
                .andExpect(jsonPath(operation + ".responses").value(not(hasKey("401"))))
                .andExpect(jsonPath(operation + ".responses").value(hasKey("400")))
                .andExpect(jsonPath(operation + ".tags").value(contains("Combination")))
                .andExpect(
                        jsonPath(
                                        schemas
                                                + "SampleCombinationItemResponse"
                                                + ".properties.requestIndex.type")
                                .value(containsInAnyOrder("integer", "null")))
                .andExpect(
                        jsonPath(
                                        schemas
                                                + "SampleCombinationResponse"
                                                + ".properties.cartCoupon.oneOf[1].type")
                                .value("null"));
        docs.andExpect(
                        jsonPath(schemas + "SampleCombinationRequest.properties.items.maxItems")
                                .value(100))
                .andExpect(
                        jsonPath(
                                        schemas
                                                + "SampleCombinationRequest.properties"
                                                + ".items.items['$ref']")
                                .value("#/components/schemas/SampleCombinationItemRequest"))
                .andExpect(
                        jsonPath(schemas + "SampleCombinationRequest.required")
                                .value(contains("items")));
        docs.andExpect(jsonPath(operation + ".description").value(not(containsString("채우지 않아"))));
        for (String status :
                List.of("512KB", "EMPTY_WISHLIST", "NO_AFFORDABLE_COMBINATION", "RECOMMENDED")) {
            docs.andExpect(jsonPath(operation + ".description").value(containsString(status)));
        }
    }

    /** 추천한 세 조합에 모두 requestIndex번 상품이 보낸 값으로 들어 있다. */
    private void assertPinned(int requestIndex, List<ObjectNode> requested) throws Exception {
        JsonNode response = read(sample(requested).andExpect(status().isOk()));

        assertThat(response.get("status").asString()).isEqualTo("RECOMMENDED");
        assertThat(response.get("combinations"))
                .extracting(combination -> combination.get("kind").asString())
                .containsExactly("MAX_DISCOUNT", "MAX_COUNT", "VARIETY");
        assertThat(response.get("combinations"))
                .allSatisfy(
                        combination ->
                                assertThat(combination.get("items"))
                                        .extracting(
                                                item -> item.get("requestIndex").asInt(-1),
                                                item -> item.get("salePrice").asInt())
                                        .contains(
                                                tuple(
                                                        requestIndex,
                                                        requested
                                                                .get(requestIndex)
                                                                .get("salePrice")
                                                                .asInt())));
    }

    /** 0번은 처음 보는 색, 짝수 번은 쿠폰가가 있고, 분류와 가격이 섞여 있다. 100원 단위로 서로 다른 가격이다. */
    private static List<ObjectNode> requested(int count) {
        String[] categories = {"TOP", "ETC", "PANTS", "SHOES", "BAG", "OUTER"};
        return IntStream.range(0, count)
                .mapToObj(
                        i -> {
                            String name = i == 0 ? "보낸 상품 0 네이비" : "보낸 상품 " + i;
                            int salePrice = 40_100 + 7_300 * i % 50_000;
                            ObjectNode item =
                                    item("브랜드", name, categories[i % categories.length], salePrice);
                            if (i % 2 == 0) {
                                item.put("couponPrice", salePrice - 1_100 - 10 * i);
                            }
                            return item;
                        })
                .toList();
    }

    private static ObjectNode item(String brand, String name, String category, int salePrice) {
        return MAPPER.createObjectNode()
                .put("brand", brand)
                .put("name", name)
                .put("category", category)
                .put("salePrice", salePrice);
    }

    private static ObjectNode withoutCategory(String name, int salePrice) {
        ObjectNode item = item("브랜드", name, "ETC", salePrice);
        item.remove("category");
        return item;
    }

    private static List<ObjectNode> numbered(int count, String nameFormat, String category) {
        return IntStream.range(0, count)
                .mapToObj(i -> item("브랜드", nameFormat.formatted(1_000 + i), category, 1_000 + i))
                .toList();
    }

    /** 상품이 가장 많은 조합의 판매가와 분류. */
    private static Map<Integer, String> categoriesByPrice(JsonNode response) {
        Map<Integer, String> categories = new TreeMap<>();
        response.get("combinations")
                .get(1)
                .get("items")
                .forEach(
                        item ->
                                categories.put(
                                        item.get("salePrice").asInt(),
                                        item.get("category").asString()));
        return categories;
    }

    private long countStatements(List<ObjectNode> items) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            sample(items).andExpect(status().isOk());
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    /** 회원이 담기 API로 상품을 담고 받은 추천 조합. 위시리스트는 나중에 담은 상품이 앞이라 거꾸로 담는다. 고정하지 않으면 mustBuyName은 null이다. */
    private JsonNode recommendToMember(List<? extends JsonNode> items, String mustBuyName)
            throws Exception {
        Long userId =
                jdbc.queryForObject(
                        "insert into users (budget, created_at, updated_at)"
                                + " values (100000, now(), now()) returning id",
                        Long.class);
        String bearer = "Bearer " + accessTokenIssuer.issue(userId).value();
        List<JsonNode> latestFirst = new ArrayList<>(items);
        Collections.reverse(latestFirst);
        mockMvc.perform(
                        post("/api/v1/wishlist-items")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body(latestFirst)))
                .andExpect(status().is2xxSuccessful());
        if (mustBuyName != null) {
            int pinned =
                    jdbc.update(
                            "update wishlist_items set is_must_buy = true where user_id = ?"
                                    + " and product_id = (select id from products where name = ?)",
                            userId,
                            mustBuyName);
            assertThat(pinned).isEqualTo(1);
        }
        return read(
                mockMvc.perform(
                                get("/api/v1/combinations/recommendations")
                                        .header(HttpHeaders.AUTHORIZATION, bearer))
                        .andExpect(status().isOk()));
    }

    /** 두 API에서 서로 다른 필드만 뺀 조합 목록. */
    private static JsonNode comparable(JsonNode response) {
        JsonNode combinations = response.get("combinations").deepCopy();
        for (JsonNode combination : combinations) {
            ((ObjectNode) combination)
                    .remove(
                            List.of(
                                    "gradeDiscountAmount",
                                    "cartCouponDiscountAmount",
                                    "belowLowestPriceCount",
                                    "itemCountAfterCouponEnds",
                                    "categoryCountAfterCouponEnds"));
            for (JsonNode item : combination.get("items")) {
                ((ObjectNode) item)
                        .remove(List.of("wishlistItemId", "isMustBuy", "requestIndex", "isSample"));
            }
        }
        return combinations;
    }

    private ResultActions sample(List<? extends JsonNode> items) throws Exception {
        return mockMvc.perform(
                post(PATH).contentType(MediaType.APPLICATION_JSON).content(body(items)));
    }

    private static String body(List<? extends JsonNode> items) {
        ObjectNode body = MAPPER.createObjectNode();
        body.putArray("items").addAll(items);
        return body.toString();
    }

    private static JsonNode read(ResultActions result) throws Exception {
        return MAPPER.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }

    /** 모든 테이블의 내용과 번호 생성기의 현재 값. */
    private TreeMap<String, String> snapshot() {
        TreeMap<String, String> contents = new TreeMap<>();
        for (String table :
                jdbc.queryForList(
                        "select tablename from pg_tables where schemaname = 'public'",
                        String.class)) {
            contents.put(
                    table,
                    jdbc.queryForObject(
                            "select coalesce(string_agg(t::text, ' ' order by t::text), '') from "
                                    + table
                                    + " t",
                            String.class));
        }
        contents.put(
                "sequences",
                jdbc.queryForObject(
                        "select string_agg(sequencename || '=' || coalesce(last_value, 0), ' '"
                                + " order by sequencename) from pg_sequences",
                        String.class));
        return contents;
    }

    private void addRule(String type, String model, String category) {
        jdbc.update(
                "insert into category_rules (type, brand, name_part, category, is_before_words,"
                        + " is_usable_when_truncated, created_at, updated_at)"
                        + " values (?, '브랜드', ?, ?, false, false, now(), now())",
                type,
                model,
                category);
    }

    private void addCoupon(String code, int discountAmount, Integer minCount, Integer minAmount) {
        jdbc.update(
                "insert into cart_coupons (event_id, code, min_count, min_amount, discount_amount,"
                        + " is_stackable, valid_from, valid_until, collected_at, created_at, updated_at)"
                        + " select id, ?, ?, ?, ?, true, starts_at, ends_at, now(), now(), now()"
                        + " from events",
                code,
                minCount,
                minAmount,
                discountAmount);
    }

    /** 상품을 만들고 1일 전부터 하루씩 거슬러 가격을 기록한다. 묶음 값은 상품 이름의 색을 뺀 값이다. */
    private void addPriceRecords(String brand, String name, int... salePrices) {
        Long productId =
                jdbc.queryForObject(
                        "insert into products (brand, name, price_group_key, created_at, updated_at)"
                                + " values (?, ?, ?, now(), now()) returning id",
                        Long.class,
                        brand,
                        name,
                        PriceGroupKey.of(brand, name));
        for (int i = 0; i < salePrices.length; i++) {
            jdbc.update(
                    "insert into price_records (id, product_id, sale_price, source, captured_on)"
                            + " values (gen_random_uuid(), ?, ?, 'USER_CAPTURE', current_date - ?)",
                    productId,
                    salePrices[i],
                    i + 1);
        }
    }
}
