package com.salect.wishlist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.TestcontainersConfiguration;
import com.salect.auth.service.AccessTokenIssuer;
import com.salect.support.Concurrently;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.regex.Matcher;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 운영진의 분류 규칙 등록을 HTTP 요청부터 실제 PostgreSQL까지 이어서 확인한다. 브랜드와 모델명은 지어낸 값이다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@TestPropertySource(
        properties = {
            "salect.admin.token=" + AdminCategoryRuleFlowTest.ADMIN_TOKEN,
            "salect.job.token=" + AdminCategoryRuleFlowTest.JOB_TOKEN
        })
@Sql(statements = "truncate users, products, category_rules restart identity cascade")
class AdminCategoryRuleFlowTest {

    static final String ADMIN_TOKEN = "test-admin-token";
    static final String JOB_TOKEN = "test-job-token";

    private static final String PATH = "/internal/admin/category-rules";
    private static final String MODEL =
            """
            {"brand": "구름상점", "model": "별빛 7", "category": "SHOES", "isBeforeWords": true}""";
    private static final String BRAND =
            """
            {"brand": "바람상점", "category": "BAG", "isUsableWhenTruncated": true}""";
    private static final String WORD =
            """
            {"brand": "구름상점", "namePart": "별털", "lastWord": "후디", "category": "OUTER"}""";
    private static final String WORD_FOR_ALL =
            """
            {"brand": null, "namePart": "달털", "lastWord": "half zip", "category": "ETC"}""";

    @Autowired private MockMvc mockMvc;
    @Autowired private AccessTokenIssuer accessTokenIssuer;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("규칙을 보낸 순서대로 저장하고 종류별 등록 수를 준다")
    void register_rules_savesAll() throws Exception {
        register(rules(List.of(MODEL), List.of(BRAND), List.of(WORD_FOR_ALL, WORD)))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"modelCount": 1, "brandCount": 1, "wordCount": 2}""",
                                        JsonCompareMode.STRICT));

        assertThat(rows())
                .containsExactly(
                        "MODEL 구름상점 별빛 7 null SHOES true false",
                        "BRAND 바람상점 null null BAG false true",
                        "WORD null 달털 half zip ETC false false",
                        "WORD 구름상점 별털 후디 OUTER false false");
    }

    @Test
    @DisplayName("다시 보내면 보낸 목록만 남고, 빈 목록을 보내면 모두 지운다")
    void register_again_replacesAll() throws Exception {
        register(rules(List.of(MODEL), List.of(BRAND), List.of(WORD))).andExpect(status().isOk());

        register(rules(List.of(model("새 모델")), List.of(), List.of(WORD)))
                .andExpect(status().isOk());
        assertThat(rows())
                .containsExactly(
                        "MODEL 구름상점 새 모델 null SHOES false false",
                        "WORD 구름상점 별털 후디 OUTER false false");

        register(rules(List.of(), List.of(), List.of()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelCount").value(0));
        assertThat(rows()).isEmpty();
    }

    @Test
    @DisplayName("등록하면 다음 담기부터 바로 쓰고, 이미 담은 상품은 다시 캡처할 때 채운다")
    void register_rules_areUsedImmediately() throws Exception {
        String bearer = "Bearer " + accessTokenIssuer.issue(createUser()).value();
        assertCategory(bearer, "별빛 7 라인", "2027-01-01T00:00:00Z", "ETC");

        register(rules(List.of(MODEL), List.of(), List.of())).andExpect(status().isOk());

        assertThat(jdbc.queryForList("select category from wishlist_items", String.class))
                .containsExactly("ETC");
        assertCategory(bearer, "별빛 7 새 라인", "2027-01-01T00:00:00Z", "SHOES");
        assertCategory(bearer, "별빛 7 라인", "2027-01-02T00:00:00Z", "SHOES");
    }

    @Test
    @DisplayName("브랜드와 말의 앞뒤 공백과 이어진 공백을 정리해 저장한다")
    void register_spaces_areNormalized() throws Exception {
        register(
                        rules(
                                List.of(
                                        MODEL.replace("구름상점", " 구름  상점 ")
                                                .replace("별빛 7", " 별빛  7 ")),
                                List.of(),
                                List.of()))
                .andExpect(status().isOk());

        assertThat(rows()).containsExactly("MODEL 구름 상점 별빛 7 null SHOES true false");
    }

    @Test
    @DisplayName("길이의 경계까지 받는다")
    void register_boundaryValues_areAccepted() throws Exception {
        register(
                        rules(
                                List.of(
                                        replaced(
                                                replaced(MODEL, "brand", text(100)),
                                                "model",
                                                text(100))),
                                List.of(replaced(BRAND, "brand", text(100))),
                                List.of(
                                        replaced(
                                                replaced(
                                                        replaced(WORD, "brand", text(100)),
                                                        "namePart",
                                                        text(100)),
                                                "lastWord",
                                                text(50)))))
                .andExpect(status().isOk());

        assertThat(rows()).hasSize(3);
    }

    @Test
    @DisplayName("종류마다 1,000개까지 받고 넘으면 C001이다")
    void register_count_isLimited() throws Exception {
        assertRejectedWithoutChange(rules(models(1_001), List.of(), List.of()));

        register(rules(models(1_000), List.of(), List.of()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modelCount").value(1_000));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"brands\": [], \"words\": []}",
                "{\"models\": [], \"words\": []}",
                "{\"models\": [], \"brands\": []}",
                "{\"models\": [null], \"brands\": [], \"words\": []}",
                "{\"models\": [], \"brands\": [null], \"words\": []}",
                "{\"models\": [], \"brands\": [], \"words\": [null]}",
                "[]"
            })
    @DisplayName("목록이 빠졌거나 null이 들어 있으면 C001이고 기존 규칙이 그대로다")
    void register_missingList_changesNothing(String request) throws Exception {
        assertRejectedWithoutChange(request);
    }

    // 정상 규칙에서 한 값만 바꾼다. null이면 그 항목을 뺀 것과 같다
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "brand         | null",
                "brand         | \" \"",
                "brand         | \"a\\u0000\"",
                "brand         | LONG 101",
                "model         | null",
                "model         | \"\"",
                "model         | \"a\\u0000\"",
                "model         | LONG 101",
                "category      | null",
                "category      | \"NOPE\"",
                "category      | 0",
                "category      | \"4\"",
                "category      | \" SHOES \"",
                "isBeforeWords | null",
                "isBeforeWords | 1",
                "isBeforeWords | \"true\""
            })
    @DisplayName("모델 규칙의 값이 틀리면 C001이고 기존 규칙이 그대로다")
    void register_invalidModel_changesNothing(String field, String value) throws Exception {
        assertRejectedWithoutChange(
                rules(
                        List.of(model("정상"), replaced(MODEL, field, valueOf(value))),
                        List.of(),
                        List.of()));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "brand                 | null",
                "brand                 | \"\"",
                "brand                 | \"a\\u0000\"",
                "brand                 | LONG 101",
                "category              | null",
                "category              | \"NOPE\"",
                "category              | \"4\"",
                "isUsableWhenTruncated | null",
                "isUsableWhenTruncated | \"true\""
            })
    @DisplayName("브랜드 규칙의 값이 틀리면 C001이고 기존 규칙이 그대로다")
    void register_invalidBrand_changesNothing(String field, String value) throws Exception {
        assertRejectedWithoutChange(
                rules(List.of(), List.of(replaced(BRAND, field, valueOf(value))), List.of()));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "brand    | \"\"",
                "brand    | \" \"",
                "brand    | \"a\\u0000\"",
                "brand    | LONG 101",
                "namePart | null",
                "namePart | \" \"",
                "namePart | \"a\\u0000\"",
                "namePart | LONG 101",
                "lastWord | null",
                "lastWord | \"\"",
                "lastWord | \"a\\u0000\"",
                "lastWord | LONG 51",
                "category | null",
                "category | \"NOPE\"",
                "category | \"4\""
            })
    @DisplayName("묶음 규칙의 값이 틀리면 C001이고, 빈 브랜드를 모든 브랜드로 보지 않는다")
    void register_invalidWord_changesNothing(String field, String value) throws Exception {
        assertRejectedWithoutChange(
                rules(List.of(), List.of(), List.of(replaced(WORD, field, valueOf(value)))));
    }

    @Test
    @DisplayName("조건이 같은 규칙이 둘이면 분류가 같든 다르든 C001이고, 표기만 다른 것도 같은 조건이다")
    void register_sameCondition_changesNothing() throws Exception {
        for (String category : List.of("SHOES", "BAG")) {
            assertRejectedWithoutChange(
                    rules(
                            List.of(
                                    """
                                    {"brand": "Cloud", "model": "Star 7", "category": "SHOES",
                                     "isBeforeWords": false}""",
                                    """
                                    {"brand": "CLOUD", "model": "STAR7", "category": "%s",
                                     "isBeforeWords": true}"""
                                            .formatted(category)),
                            List.of(),
                            List.of()));
            assertRejectedWithoutChange(
                    rules(
                            List.of(),
                            List.of(
                                    """
                                    {"brand": "Cloud", "category": "SHOES",
                                     "isUsableWhenTruncated": false}""",
                                    """
                                    {"brand": "cloud", "category": "%s",
                                     "isUsableWhenTruncated": true}"""
                                            .formatted(category)),
                            List.of()));
            assertRejectedWithoutChange(
                    rules(
                            List.of(),
                            List.of(),
                            List.of(
                                    """
                                    {"namePart": "Fur", "lastWord": "half zip",
                                     "category": "SHOES"}""",
                                    """
                                    {"brand": null, "namePart": "FUR", "lastWord": "HalfZip",
                                     "category": "%s"}"""
                                            .formatted(category))));
        }
    }

    @Test
    @DisplayName("브랜드나 말이 하나라도 다르면 함께 등록한다")
    void register_differentConditions_areAccepted() throws Exception {
        register(
                        rules(
                                List.of(MODEL, MODEL.replace("구름상점", "구름 상점"), model("별빛 8")),
                                List.of(BRAND, BRAND.replace("바람상점", "구름상점")),
                                List.of(
                                        WORD,
                                        replaced(WORD, "brand", "null"),
                                        WORD.replace("후디", "후드"),
                                        WORD.replace("별털", "달털"))))
                .andExpect(status().isOk());

        assertThat(rows()).hasSize(9);
    }

    @Test
    @DisplayName("몇 번째 규칙의 어느 값이 틀렸는지, 무엇이 겹치는지 알려 준다")
    void register_invalid_reportsField() throws Exception {
        register(rules(List.of(MODEL, replaced(MODEL, "model", "\"\"")), List.of(), List.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field").value(hasItem("models[1].model")));
        register(rules(List.of(MODEL, MODEL), List.of(), List.of()))
                .andExpect(status().isBadRequest())
                .andExpect(
                        jsonPath("$.fieldErrors[*].reason")
                                .value(hasItem("브랜드와 모델명이 같은 규칙이 있습니다")));
    }

    @Test
    @DisplayName("ADMIN_TOKEN이 없거나 틀리거나, 작업 토큰이나 Access Token이면 401(A001)이다")
    void register_withoutAdminToken_returnsA001() throws Exception {
        assertA001(null, null);
        assertA001("X-Admin-Token", "wrong");
        assertA001("X-Admin-Token", JOB_TOKEN);
        assertA001("X-Job-Token", JOB_TOKEN);
        assertA001(
                HttpHeaders.AUTHORIZATION,
                "Bearer " + accessTokenIssuer.issue(createUser()).value());

        assertThat(rows()).isEmpty();
    }

    @Test
    @DisplayName("운영진 API는 Swagger 문서에 나오지 않는다")
    void register_isNotDocumented() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsStringIgnoringCase("category-rules"))))
                .andExpect(content().string(not(containsStringIgnoringCase("CategoryRule"))));
    }

    @RepeatedTest(20)
    @DisplayName("동시에 다르게 등록해도 모두 성공하고 한 요청의 규칙만 온전히 남는다")
    void register_concurrently_keepsOneOfThem() throws Exception {
        List<String> firstModels = models(30);
        String first = rules(firstModels, List.of(BRAND), List.of());
        String second = rules(models(20).reversed(), List.of(), List.of(WORD));

        List<Object> statuses =
                Concurrently.run(
                        statusOf(first), statusOf(second), statusOf(first), statusOf(second));

        assertThat(statuses).containsOnly(200);
        Map<String, Long> counts =
                rows().stream()
                        .collect(
                                Collectors.groupingBy(
                                        row -> row.split(" ")[0], Collectors.counting()));
        assertThat(counts)
                .isIn(Map.of("MODEL", 30L, "BRAND", 1L), Map.of("MODEL", 20L, "WORD", 1L));
    }

    private void assertCategory(String bearer, String name, String capturedAt, String expected)
            throws Exception {
        mockMvc.perform(
                        post("/api/v1/wishlist-items")
                                .header(HttpHeaders.AUTHORIZATION, bearer)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"items": [{"brand": "구름상점", "name": "%s",
                                          "salePrice": 10000, "capturedAt": "%s"}]}"""
                                                .formatted(name, capturedAt)))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.results[0].item.category").value(expected));
    }

    private void assertRejectedWithoutChange(String request) throws Exception {
        register(rules(List.of(MODEL), List.of(BRAND), List.of(WORD))).andExpect(status().isOk());
        List<Map<String, Object>> before = jdbc.queryForList("select * from category_rules");

        register(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        assertThat(jdbc.queryForList("select * from category_rules")).isEqualTo(before);
    }

    private void assertA001(String header, String value) throws Exception {
        var request =
                put(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rules(List.of(MODEL), List.of(), List.of()));
        if (header != null) {
            request.header(header, value);
        }
        mockMvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    private Callable<Object> statusOf(String body) {
        return () -> register(body).andReturn().getResponse().getStatus();
    }

    private ResultActions register(String body) throws Exception {
        return mockMvc.perform(
                put(PATH)
                        .header("X-Admin-Token", ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private static String rules(List<String> models, List<String> brands, List<String> words) {
        return "{\"models\": %s, \"brands\": %s, \"words\": %s}".formatted(models, brands, words);
    }

    private static List<String> models(int count) {
        return IntStream.range(0, count).mapToObj(i -> model("모델 " + i)).toList();
    }

    private static String model(String model) {
        return """
        {"brand": "구름상점", "model": "%s", "category": "SHOES", "isBeforeWords": false}"""
                .formatted(model);
    }

    /** "LONG 101"은 101자 문자열이다. */
    private static String valueOf(String value) {
        return value.startsWith("LONG ") ? text(Integer.parseInt(value.substring(5))) : value;
    }

    private static String text(int length) {
        return "\"" + "가".repeat(length) + "\"";
    }

    /** JSON에서 이 항목의 값만 바꾼다. */
    private static String replaced(String json, String field, String value) {
        String changed =
                json.replaceFirst(
                        "\"" + field + "\": (\"[^\"]*\"|[^,}]+)",
                        Matcher.quoteReplacement("\"" + field + "\": " + value));
        assertThat(changed).isNotEqualTo(json);
        return changed;
    }

    private List<String> rows() {
        return jdbc.query(
                "select * from category_rules order by id",
                (row, index) ->
                        "%s %s %s %s %s %s %s"
                                .formatted(
                                        row.getString("type"),
                                        row.getString("brand"),
                                        row.getString("name_part"),
                                        row.getString("last_word"),
                                        row.getString("category"),
                                        row.getBoolean("is_before_words"),
                                        row.getBoolean("is_usable_when_truncated")));
    }

    private Long createUser() {
        return jdbc.queryForObject(
                "insert into users (created_at, updated_at) values (now(), now()) returning id",
                Long.class);
    }
}
