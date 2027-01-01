package com.salect.wishlist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.salect.TestcontainersConfiguration;
import com.salect.auth.service.AccessTokenIssuer;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 담기부터 탈퇴까지를 HTTP 요청으로 이어서 확인하고, 문서가 실제 API와 같은지 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Sql(statements = "truncate users, products restart identity cascade")
class WishlistFlowTest {

    private static final String PATH = "/api/v1/wishlist-items";
    private static final String DOCS = "$.paths['/api/v1/wishlist-items']";
    private static final String DOCS_PRICE_RECORDS =
            "$.paths['/api/v1/wishlist-items/{itemId}/price-records']";
    private static final String DOCS_CONFIRMATION =
            "$.paths['/api/v1/wishlist-items/{itemId}/price-confirmation']";
    private static final String DOCS_ITEM = "$.paths['/api/v1/wishlist-items/{itemId}']";
    private static final String EXAMPLES = ".content['application/problem+json'].examples";
    private static final String SCHEMAS = "$.components.schemas.";

    @Autowired private MockMvc mockMvc;
    @Autowired private AccessTokenIssuer accessTokenIssuer;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("담고, 다시 담고, 고치고, 지우고, 탈퇴하면 공용 가격 기록만 남는다")
    void wishlist_wholeFlow() throws Exception {
        String token = signedUpUserToken();
        String otherToken = signedUpUserToken();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        String firstDay = now.minus(Duration.ofDays(2)).toString();
        String nextDay = now.minus(Duration.ofDays(1)).toString();

        ResultActions added = add(token, 52_000, firstDay);
        added.andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].status").value("ADDED"))
                .andExpect(jsonPath("$.results[0].item.category").value("TOP"));
        int itemId =
                JsonPath.read(
                        added.andReturn().getResponse().getContentAsString(),
                        "$.results[0].item.id");
        add(token, 49_000, nextDay)
                .andExpect(jsonPath("$.results[0].status").value("ALREADY_IN"))
                .andExpect(jsonPath("$.results[0].previousSalePrice").value(52_000));

        String update = "{\"name\": \"내 후드\", \"isMustBuy\": true, \"category\": \"BAG\"}";
        perform(otherToken, json(patch(PATH + "/" + itemId), update))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("W001"));
        perform(token, json(patch(PATH + "/" + itemId), update)).andExpect(status().isOk());
        perform(otherToken, delete(PATH + "?ids=" + itemId)).andExpect(status().isNoContent());
        perform(token, get(PATH))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].name").value("내 후드"))
                .andExpect(jsonPath("$.items[0].salePrice").value(49_000))
                .andExpect(jsonPath("$.items[0].isMustBuy").value(true))
                .andExpect(jsonPath("$.items[0].category").value("BAG"))
                .andExpect(jsonPath("$.items[0].addedAt").value(firstDay));

        perform(token, delete(PATH + "?ids=" + itemId)).andExpect(status().isNoContent());
        perform(token, get(PATH)).andExpect(jsonPath("$.items").isEmpty());

        add(token, 49_000, nextDay);
        perform(token, delete("/api/v1/users/me")).andExpect(status().isOk());
        assertThat(count("wishlist_items")).isZero();
        assertThat(count("price_records")).isEqualTo(2);
        add(token, 49_000, nextDay)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    @Test
    @DisplayName("다른 회원이 어제 담은 다른 색의 가격과 비교하고, 그 회원의 상품명은 내려주지 않는다")
    void priceRecords_wholeFlow() throws Exception {
        String token = signedUpUserToken();
        String otherToken = signedUpUserToken();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        add(otherToken, "Hoodie Navy", 62_500, now.minus(Duration.ofDays(1)).toString());

        ResultActions added = add(token, "hoodie Black", 60_000, now.toString());

        added.andExpect(jsonPath("$.results[0].item.priceComparison.reliability").value("OBSERVED"))
                .andExpect(jsonPath("$.results[0].item.priceComparison.discountRate").value(4));
        int itemId =
                JsonPath.read(
                        added.andReturn().getResponse().getContentAsString(),
                        "$.results[0].item.id");
        String priceRecords = PATH + "/" + itemId + "/price-records";
        perform(token, get(priceRecords))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lowestPrice").value(62_500))
                .andExpect(jsonPath("$.discountRate").value(4))
                .andExpect(jsonPath("$.priceLevel").value(nullValue()))
                .andExpect(jsonPath("$.priceRange.lowestPrice").value(60_000))
                .andExpect(jsonPath("$.priceRange.highestPrice").value(62_500))
                .andExpect(jsonPath("$.records.length()").value(2))
                .andExpect(jsonPath("$.records[1].colorName").value("Navy"))
                .andExpect(content().string(not(containsStringIgnoringCase("hoodie"))));
        perform(otherToken, get(priceRecords))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("W001"));
        perform(token, get(PATH + "/abc/price-records"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));
    }

    @Test
    @DisplayName("이상한 가격은 보통 가격을 알려 주고, 확인하기 전까지 다른 회원의 가격 기록에 나오지 않는다")
    void priceConfirmation_wholeFlow() throws Exception {
        String token = signedUpUserToken();
        String otherToken = signedUpUserToken();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        ResultActions others = add(otherToken, 60_000, now.minus(Duration.ofDays(1)).toString());
        others.andExpect(jsonPath("$.results[0].priceCheck").value(nullValue()));
        String othersRecords = PATH + "/" + itemId(others) + "/price-records";

        ResultActions added = add(token, 30_000, now.toString());

        added.andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].item.salePrice").value(30_000))
                .andExpect(jsonPath("$.results[0].priceCheck.usualPrice").value(60_000));
        perform(otherToken, get(othersRecords)).andExpect(jsonPath("$.recordCount").value(1));
        String seenPrice = "{\"salePrice\": 30000}";
        String confirmation = PATH + "/" + itemId(added) + "/price-confirmation";
        perform(otherToken, json(post(confirmation), seenPrice))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("W001"));
        for (int i = 0; i < 2; i++) {
            perform(token, json(post(confirmation), seenPrice))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.salePrice").value(30_000));
        }
        perform(otherToken, get(othersRecords)).andExpect(jsonPath("$.recordCount").value(2));
    }

    @Test
    @DisplayName("Swagger 문서에 여섯 API와 에러 예시가 있다")
    void wishlist_apis_areDocumented() throws Exception {
        docs().andExpect(jsonPath(DOCS + ".get.summary").isNotEmpty())
                .andExpect(jsonPath(DOCS + ".get.responses['401']" + EXAMPLES + ".A001").exists())
                .andExpect(jsonPath(DOCS + ".post.summary").isNotEmpty())
                .andExpect(jsonPath(DOCS + ".post.responses['200']").exists())
                .andExpect(jsonPath(DOCS + ".post.responses['400']" + EXAMPLES + ".C001").exists())
                .andExpect(jsonPath(DOCS + ".post.responses['409']" + EXAMPLES + ".W002").exists())
                .andExpect(jsonPath(DOCS + ".delete.summary").isNotEmpty())
                .andExpect(jsonPath(DOCS + ".delete.parameters.length()").value(1))
                .andExpect(jsonPath(DOCS + ".delete.parameters[0].name").value("ids"))
                .andExpect(jsonPath(DOCS + ".delete.responses['204']").exists())
                .andExpect(
                        jsonPath(DOCS + ".delete.responses['400']" + EXAMPLES + ".C001").exists())
                .andExpect(jsonPath(DOCS_PRICE_RECORDS + ".get.summary").isNotEmpty())
                .andExpect(
                        jsonPath(DOCS_PRICE_RECORDS + ".get.responses['400']" + EXAMPLES + ".C001")
                                .exists())
                .andExpect(
                        jsonPath(DOCS_PRICE_RECORDS + ".get.responses['404']" + EXAMPLES + ".W001")
                                .exists())
                .andExpect(jsonPath(DOCS_CONFIRMATION + ".post.summary").isNotEmpty())
                .andExpect(jsonPath(DOCS_CONFIRMATION + ".post.requestBody").exists())
                .andExpect(
                        jsonPath(DOCS_CONFIRMATION + ".post.responses['401']" + EXAMPLES + ".A001")
                                .exists())
                .andExpect(
                        jsonPath(DOCS_CONFIRMATION + ".post.responses['404']" + EXAMPLES + ".W001")
                                .exists())
                .andExpect(jsonPath(DOCS_ITEM + ".patch.summary").isNotEmpty())
                .andExpect(
                        jsonPath(DOCS_ITEM + ".patch.responses['400']" + EXAMPLES + ".C001")
                                .exists())
                .andExpect(
                        jsonPath(DOCS_ITEM + ".patch.responses['404']" + EXAMPLES + ".W001")
                                .exists());
    }

    @Test
    @DisplayName("Swagger 문서의 필드 이름과 필수 값이 실제 요청·응답과 같다")
    void wishlist_schemas_matchContract() throws Exception {
        docs().andExpect(
                        jsonPath(SCHEMAS + "WishlistItemResponse.properties.keys()")
                                .value(
                                        containsInAnyOrder(
                                                "id",
                                                "brand",
                                                "name",
                                                "category",
                                                "subCategory",
                                                "salePrice",
                                                "couponPrice",
                                                "gradeDiscountAmount",
                                                "expectedPrice",
                                                "optionText",
                                                "isMustBuy",
                                                "addedAt",
                                                "priceComparison",
                                                "priceCheck",
                                                "colorName",
                                                "priceChange")))
                .andExpect(
                        jsonPath(
                                        SCHEMAS
                                                + "WishlistItemResponse.properties.priceChange.oneOf[1].type")
                                .value("null"))
                .andExpect(
                        jsonPath(SCHEMAS + "PriceChangeResponse.properties.keys()")
                                .value(
                                        containsInAnyOrder(
                                                "addedPrice", "changeAmount", "changedAt")))
                .andExpect(
                        jsonPath(SCHEMAS + "WishlistItemResponse.properties.priceCheck.description")
                                .isNotEmpty())
                .andExpect(
                        jsonPath(
                                        SCHEMAS
                                                + "WishlistItemResponse.properties.priceCheck.oneOf[1].type")
                                .value("null"))
                .andExpect(
                        jsonPath(SCHEMAS + "WishlistAddResult.properties.priceCheck.description")
                                .isNotEmpty())
                .andExpect(
                        jsonPath(SCHEMAS + "WishlistItemResponse.properties.colorName.description")
                                .isNotEmpty())
                .andExpect(
                        jsonPath(SCHEMAS + "WishlistAddResult.properties.keys()")
                                .value(
                                        containsInAnyOrder(
                                                "status",
                                                "previousSalePrice",
                                                "item",
                                                "priceCheck")))
                .andExpect(
                        jsonPath(
                                        SCHEMAS
                                                + "WishlistAddResult.properties.priceCheck.oneOf[0]['$ref']")
                                .value("#/components/schemas/PriceCheckResponse"))
                .andExpect(
                        jsonPath(SCHEMAS + "WishlistAddResult.properties.priceCheck.oneOf[1].type")
                                .value("null"))
                .andExpect(
                        jsonPath(SCHEMAS + "PriceCheckResponse.properties.keys()")
                                .value(containsInAnyOrder("usualPrice")))
                .andExpect(
                        jsonPath(SCHEMAS + "PriceComparisonResponse.properties.keys()")
                                .value(
                                        containsInAnyOrder(
                                                "reliability",
                                                "lowestPrice",
                                                "lowestRecordedOn",
                                                "discountRate")))
                .andExpect(
                        jsonPath(SCHEMAS + "WishlistPriceRecordsResponse.properties.keys()")
                                .value(
                                        containsInAnyOrder(
                                                "reliability",
                                                "recordCount",
                                                "lowestPrice",
                                                "lowestRecordedOn",
                                                "lowestColorName",
                                                "highestPrice",
                                                "highestRecordedOn",
                                                "highestColorName",
                                                "discountRate",
                                                "priceLevel",
                                                "priceRange",
                                                "isOtherColorIncluded",
                                                "records",
                                                "cartCoupon")))
                .andExpect(
                        jsonPath(
                                        SCHEMAS
                                                + "WishlistPriceRecordsResponse.properties.cartCoupon.oneOf[0]['$ref']")
                                .value("#/components/schemas/AppliedCartCouponResponse"))
                .andExpect(
                        jsonPath(
                                        SCHEMAS
                                                + "WishlistPriceRecordsResponse.properties.cartCoupon.oneOf[1].type")
                                .value("null"))
                .andExpect(
                        jsonPath(
                                        SCHEMAS
                                                + "WishlistPriceRecordsResponse.properties.cartCoupon.description")
                                .isNotEmpty())
                .andExpect(
                        jsonPath(
                                        SCHEMAS
                                                + "WishlistPriceRecordsResponse.properties.priceRange.oneOf[1].type")
                                .value("null"))
                .andExpect(
                        jsonPath(
                                        SCHEMAS
                                                + "WishlistPriceRecordsResponse.properties.priceLevel.type")
                                .value(containsInAnyOrder("string", "null")))
                .andExpect(
                        jsonPath(
                                        SCHEMAS
                                                + "WishlistPriceRecordsResponse.properties.priceLevel.enum")
                                .value(containsInAnyOrder("CHEAP", "AVERAGE", "EXPENSIVE")))
                .andExpect(
                        jsonPath(
                                        SCHEMAS
                                                + "WishlistPriceRecordsResponse.properties.priceLevel.description")
                                .isNotEmpty())
                .andExpect(
                        jsonPath(SCHEMAS + "WishlistPriceRangeResponse.properties.keys()")
                                .value(
                                        containsInAnyOrder(
                                                "lowestPrice",
                                                "lowestColorName",
                                                "highestPrice",
                                                "highestColorName")))
                .andExpect(
                        jsonPath(SCHEMAS + "WishlistAddItemRequest.properties.keys()")
                                .value(
                                        containsInAnyOrder(
                                                "brand",
                                                "name",
                                                "category",
                                                "subCategory",
                                                "salePrice",
                                                "couponPrice",
                                                "capturedAt",
                                                "isManualInput",
                                                "isEdited")))
                .andExpect(
                        jsonPath(SCHEMAS + "WishlistAddItemRequest.required")
                                .value(containsInAnyOrder("name", "salePrice")))
                .andExpect(
                        jsonPath(SCHEMAS + "WishlistUpdateRequest.properties.keys()")
                                .value(
                                        containsInAnyOrder(
                                                "name",
                                                "salePrice",
                                                "optionText",
                                                "isMustBuy",
                                                "category")))
                .andExpect(jsonPath(SCHEMAS + "WishlistUpdateRequest.required").doesNotExist())
                .andExpect(
                        jsonPath(SCHEMAS + "WishlistPriceConfirmRequest.required")
                                .value(containsInAnyOrder("salePrice")));
    }

    private ResultActions docs() throws Exception {
        return mockMvc.perform(get("/v3/api-docs"));
    }

    private ResultActions add(String token, int salePrice, String capturedAt) throws Exception {
        return add(token, "Hoodie", salePrice, capturedAt);
    }

    private ResultActions add(String token, String name, int salePrice, String capturedAt)
            throws Exception {
        return perform(
                token,
                json(
                        post(PATH),
                        """
                        {"items": [{"brand": "브랜드", "name": "%s", "salePrice": %d,
                          "capturedAt": "%s"}]}"""
                                .formatted(name, salePrice, capturedAt)));
    }

    private static int itemId(ResultActions added) throws Exception {
        return JsonPath.read(
                added.andReturn().getResponse().getContentAsString(), "$.results[0].item.id");
    }

    private static MockHttpServletRequestBuilder json(
            MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private ResultActions perform(String token, MockHttpServletRequestBuilder request)
            throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private String signedUpUserToken() {
        Long userId =
                jdbc.queryForObject(
                        "insert into users (created_at, updated_at) values (now(), now())"
                                + " returning id",
                        Long.class);
        return accessTokenIssuer.issue(userId).value();
    }

    private Integer count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }
}
