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
import java.util.TreeMap;
import java.util.stream.IntStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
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
@Sql(statements = "truncate users, products, events restart identity cascade")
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
    @DisplayName("같은 상품을 담은 등급 없는 회원(예산 10만 원)의 추천 조합과 금액·쿠폰·상품이 같다")
    void sample_sameProducts_equalsMemberRecommendation(int requestedCount) throws Exception {
        addCoupon("three", 5_000, 3, null);
        addCoupon("expensive", 9_000, null, 90_000);
        // 보낸 상품 0은 처음 보는 색이고, 색만 다른 상품의 가격 기록만 있다
        addPriceRecords("브랜드", "보낸 상품 0 블랙", 90_000, 80_000);
        addPriceRecords("브랜드", "보낸 상품 2", 60_000, 70_000);
        addPriceRecords("예시", "가짜 코트", 150_000, 140_000);
        List<ObjectNode> requested = requested(requestedCount);

        JsonNode sample = read(sample(requested).andExpect(status().isOk()));

        List<JsonNode> all = new ArrayList<>(requested);
        for (JsonNode item : MAPPER.readTree(SAMPLES)) {
            if (all.size() < 10) {
                all.add(item);
            }
        }
        JsonNode member = recommendToMember(all);
        assertThat(sample.get("status").asString()).isEqualTo("RECOMMENDED");
        for (String field :
                List.of("status", "budget", "isCartCouponAvailable", "isSameForAllKinds")) {
            assertThat(sample.get(field)).as(field).isEqualTo(member.get(field));
        }
        assertThat(comparable(sample)).isEqualTo(comparable(member));
        assertThat(comparable(sample).toString()).contains("expectedPrice", "cartCoupon");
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
        recommendToMember(List.of(item("브랜드", "보낸 상품 1", "TOP", 10_000)));
        TreeMap<String, String> before = snapshot();
        assertThat(before).containsKeys("products", "price_records", "wishlist_items", "sequences");

        sample(requested(0)).andExpect(status().isOk());
        sample(requested(30)).andExpect(status().isOk());

        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    @DisplayName("상품과 가격 기록이 쌓여 있어도 100개를 1초 안에 계산하고, 조회 수는 상품 수와 관계없이 3번이다")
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
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(3);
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
        for (String status :
                List.of("512KB", "EMPTY_WISHLIST", "NO_AFFORDABLE_COMBINATION", "RECOMMENDED")) {
            docs.andExpect(jsonPath(operation + ".description").value(containsString(status)));
        }
    }

    /** 0번은 처음 보는 색, 짝수 번은 쿠폰가가 있고, 분류와 가격이 섞여 있다. 100원 단위로 서로 다른 가격이다. */
    private static List<ObjectNode> requested(int count) {
        String[] categories = {"TOP", "OUTER", "PANTS", "SHOES", "BAG", "ETC"};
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

    /** 회원이 담기 API로 상품을 담고 받은 추천 조합. 위시리스트는 나중에 담은 상품이 앞이라 거꾸로 담는다. */
    private JsonNode recommendToMember(List<? extends JsonNode> items) throws Exception {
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
        return read(
                mockMvc.perform(
                                get("/api/v1/combinations/recommendations")
                                        .header(HttpHeaders.AUTHORIZATION, bearer))
                        .andExpect(status().isOk()));
    }

    /** 두 API의 상품에서 서로 다른 필드만 뺀 조합 목록. */
    private static JsonNode comparable(JsonNode response) {
        JsonNode combinations = response.get("combinations").deepCopy();
        for (JsonNode combination : combinations) {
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
