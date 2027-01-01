package com.salect.wishlist.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.service.AccessTokenIssuer;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import com.salect.pricing.domain.CouponSource;
import com.salect.pricing.dto.AppliedCartCouponResponse;
import com.salect.product.domain.PriceLevel;
import com.salect.product.domain.PriceReliability;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.dto.PriceChangeResponse;
import com.salect.wishlist.dto.PriceCheckResponse;
import com.salect.wishlist.dto.PriceComparisonResponse;
import com.salect.wishlist.dto.WishlistAddItemRequest;
import com.salect.wishlist.dto.WishlistAddRequest;
import com.salect.wishlist.dto.WishlistAddResponse;
import com.salect.wishlist.dto.WishlistAddResult;
import com.salect.wishlist.dto.WishlistAddStatus;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.dto.WishlistPriceRangeResponse;
import com.salect.wishlist.dto.WishlistPriceRecordResponse;
import com.salect.wishlist.dto.WishlistPriceRecordsResponse;
import com.salect.wishlist.dto.WishlistResponse;
import com.salect.wishlist.dto.WishlistUpdateRequest;
import com.salect.wishlist.service.WishlistPriceRecordService;
import com.salect.wishlist.service.WishlistService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(WishlistController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
class WishlistControllerTest {

    private static final String PATH = "/api/v1/wishlist-items";
    private static final Instant CAPTURED_AT = Instant.parse("2026-12-20T05:12:00Z");
    private static final String VALID_ITEM =
            """
            {"name": "Hoodie", "salePrice": 1000, "capturedAt": "2026-12-20T05:12:00Z"}""";
    private static final WishlistItemResponse ITEM =
            new WishlistItemResponse(
                    1L,
                    "브랜드",
                    "Hoodie",
                    ProductCategory.TOP,
                    "니트",
                    49_000,
                    null,
                    1_960,
                    47_040,
                    null,
                    true,
                    CAPTURED_AT,
                    new PriceComparisonResponse(
                            PriceReliability.OBSERVED, 51_000, LocalDate.parse("2026-12-02"), 4),
                    new PriceCheckResponse(98_000),
                    "Navy",
                    new PriceChangeResponse(
                            51_000, -2_000, Instant.parse("2026-12-21T05:12:00.123456Z")));

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @MockitoBean private WishlistService wishlistService;
    @MockitoBean private WishlistPriceRecordService priceRecordService;

    @Test
    @DisplayName("담기 요청의 모든 값을 넘기고 상태, 이전 판매가, 상품, 보통 가격을 준다")
    void add_validRequest_returnsResults() throws Exception {
        WishlistAddRequest expected =
                new WishlistAddRequest(
                        List.of(
                                new WishlistAddItemRequest(
                                        "브랜드",
                                        "Hoodie",
                                        ProductCategory.TOP,
                                        "니트",
                                        49_000,
                                        45_000,
                                        CAPTURED_AT,
                                        true,
                                        true)));
        given(wishlistService.add(42L, expected))
                .willReturn(
                        new WishlistAddResponse(
                                List.of(
                                        new WishlistAddResult(
                                                WishlistAddStatus.ALREADY_IN,
                                                52_000,
                                                ITEM,
                                                new PriceCheckResponse(100_000)))));

        add("""
                        {"brand": "브랜드", "name": "Hoodie", "category": "TOP",
                         "subCategory": "니트", "salePrice": 49000, "couponPrice": 45000,
                         "capturedAt": "2026-12-20T05:12:00Z", "isManualInput": true,
                         "isEdited": true}""")
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"results": [{"status": "ALREADY_IN",
                                          "previousSalePrice": 52000,
                                          "item": {"id": 1, "brand": "브랜드", "name": "Hoodie",
                                            "category": "TOP", "subCategory": "니트",
                                            "salePrice": 49000, "couponPrice": null,
                                            "gradeDiscountAmount": 1960, "expectedPrice": 47040,
                                            "optionText": null, "isMustBuy": true,
                                            "addedAt": "2026-12-20T05:12:00Z",
                                            "priceComparison": {"reliability": "OBSERVED",
                                              "lowestPrice": 51000,
                                              "lowestRecordedOn": "2026-12-02",
                                              "discountRate": 4},
                                            "priceCheck": {"usualPrice": 98000},
                                            "colorName": "Navy",
                                            "priceChange": {"addedPrice": 51000,
                                              "changeAmount": -2000,
                                              "changedAt": "2026-12-21T05:12:00Z"}},
                                          "priceCheck": {"usualPrice": 100000}}]}""",
                                        JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("필수 값만 보내면 분류는 ETC, 직접 입력하거나 편집하지 않은 것으로 본다")
    void add_onlyRequiredFields_usesDefaults() throws Exception {
        add(VALID_ITEM).andExpect(status().isOk());

        then(wishlistService)
                .should()
                .add(
                        42L,
                        new WishlistAddRequest(
                                List.of(
                                        new WishlistAddItemRequest(
                                                null,
                                                "Hoodie",
                                                ProductCategory.ETC,
                                                null,
                                                1_000,
                                                null,
                                                CAPTURED_AT,
                                                false,
                                                false))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ", \"capturedAt\": null"})
    @DisplayName("capturedAt이 없거나 null이면 찍은 날짜를 모르는 캡처로 받는다")
    void add_withoutCapturedAt_isAccepted(String capturedAt) throws Exception {
        add("{\"name\": \"Hoodie\", \"salePrice\": 1000%s}".formatted(capturedAt))
                .andExpect(status().isOk());

        assertThat(addedItem().capturedAt()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"true, true", "false, false", "null, false"})
    @DisplayName("isEdited는 true일 때만 편집한 캡처이고 null이면 false로 본다")
    void add_isEdited_isPassed(String isEdited, boolean expected) throws Exception {
        add("{\"name\": \"Hoodie\", \"salePrice\": 1000, \"isEdited\": %s}".formatted(isEdited))
                .andExpect(status().isOk());

        assertThat(addedItem().isEdited()).isEqualTo(expected);
    }

    static Stream<String> invalidItems() {
        String name = "\"name\": \"Hoodie\"";
        String capturedAt = "\"capturedAt\": \"2026-12-20T05:12:00Z\"";
        String price = "\"salePrice\": 1000";
        return Stream.of(
                "null",
                "{%s, %s}".formatted(price, capturedAt),
                "{\"name\": \" \u3000\", %s, %s}".formatted(price, capturedAt),
                "{\"name\": \"%s\", %s, %s}".formatted("가".repeat(201), price, capturedAt),
                "{%s, %s}".formatted(name, capturedAt),
                "{%s, \"salePrice\": 0, %s}".formatted(name, capturedAt),
                "{%s, \"salePrice\": 100000001, %s}".formatted(name, capturedAt),
                "{%s, %s, \"couponPrice\": 0, %s}".formatted(name, price, capturedAt),
                "{%s, %s, \"couponPrice\": 1001, %s}".formatted(name, price, capturedAt),
                "{%s, %s, %s, \"brand\": \"%s\"}"
                        .formatted(name, price, capturedAt, "가".repeat(101)),
                "{%s, %s, %s, \"subCategory\": \"%s\"}"
                        .formatted(name, price, capturedAt, "가".repeat(31)),
                "{%s, %s, %s, \"category\": \"HAT\"}".formatted(name, price, capturedAt),
                "{%s, %s, \"capturedAt\": 1e30}".formatted(name, price),
                "{%s, %s, \"capturedAt\": \"-1000000001-01-01T00:00:00Z\"}".formatted(name, price));
    }

    @ParameterizedTest
    @MethodSource("invalidItems")
    @DisplayName("상품 하나라도 틀리면 C001이고 아무것도 담지 않는다")
    void add_oneInvalidItem_addsNothing(String invalidItem) throws Exception {
        add(VALID_ITEM, invalidItem)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(wishlistService).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({
        "brand, \\u0000",
        "brand, \\ud83d",
        "name, \\u0000",
        "name, \\ud83d",
        "name, \\ude00",
        "subCategory, \\u0000",
        "subCategory, \\ud83d"
    })
    @DisplayName("저장할 수 없는 글자(NUL, 짝 없는 서로게이트)가 있으면 그 필드의 C001이다")
    void add_unstorableText_isRejected(String field, String character) throws Exception {
        String name = field.equals("name") ? "" : "\"name\": \"Hoodie\",";

        add("""
                        {%s "%s": "가%s나", "salePrice": 1000,
                         "capturedAt": "2026-12-20T05:12:00Z"}"""
                        .formatted(name, field, character))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("items[0]." + field));

        then(wishlistService).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"😀", "\\ud83d\\ude00"})
    @DisplayName("정상 이모지는 받는다")
    void add_emoji_isAccepted(String emoji) throws Exception {
        add("""
                        {"brand": "%1$s", "name": "%1$s", "subCategory": "%1$s", "salePrice": 1000,
                         "capturedAt": "2026-12-20T05:12:00Z"}"""
                        .formatted(emoji))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "2019-12-31T23:59:59Z",
                "1970-01-01T00:00:00Z",
                "-1000000000-01-01T00:00:00Z"
            })
    @DisplayName("2020년보다 이른 capturedAt은 그 필드의 C001이다")
    void add_capturedBefore2020_isRejected(String capturedAt) throws Exception {
        add("{\"name\": \"Hoodie\", \"salePrice\": 1000, \"capturedAt\": \"%s\"}"
                        .formatted(capturedAt))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("items[0].capturedAt"));

        then(wishlistService).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("2020-01-01T00:00:00Z에 캡처한 상품은 받는다")
    void add_capturedAtLowerBound_isAccepted() throws Exception {
        add("""
                        {"name": "Hoodie", "salePrice": 1000,
                         "capturedAt": "2020-01-01T00:00:00Z"}""")
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("쿠폰가가 판매가보다 크면 couponPrice의 fieldErrors로 알려 준다")
    void add_couponAboveSalePrice_hasFieldError() throws Exception {
        add("""
                        {"name": "Hoodie", "salePrice": 1000, "couponPrice": 1001,
                         "capturedAt": "2026-12-20T05:12:00Z"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("items[0].couponPrice"))
                .andExpect(jsonPath("$.fieldErrors[0].value").value("1001"))
                .andExpect(jsonPath("$.fieldErrors[0].reason").value("쿠폰가는 판매가보다 클 수 없습니다"));
    }

    @Test
    @DisplayName("가격 1원과 1억 원, 판매가와 같은 쿠폰가는 받는다")
    void add_boundaryPrices_areAccepted() throws Exception {
        String item =
                """
                {"name": "Hoodie", "salePrice": %1$d, "couponPrice": %1$d,
                 "capturedAt": "2026-12-20T05:12:00Z"}""";

        add(item.formatted(1), item.formatted(100_000_000)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({"0, 400", "200, 200", "201, 400"})
    @DisplayName("한 번에 1~200개만 담을 수 있다")
    void add_itemCount_isLimited(int count, int expectedStatus) throws Exception {
        add(Collections.nCopies(count, VALID_ITEM).toArray(String[]::new))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    @DisplayName("items가 없으면 C001이다")
    void add_withoutItems_isInvalid() throws Exception {
        perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));
    }

    @Test
    @DisplayName("500개를 넘으면 409(W002)다")
    void add_overLimit_returnsConflict() throws Exception {
        willThrow(new BusinessException(ErrorCode.WISHLIST_LIMIT_EXCEEDED))
                .given(wishlistService)
                .add(any(), any());

        add(VALID_ITEM)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("W002"));
    }

    @Test
    @DisplayName("목록은 items에 담아 준다")
    void getItems_returnsItems() throws Exception {
        given(wishlistService.getItems(42L)).willReturn(new WishlistResponse(List.of(ITEM)));

        perform(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(1))
                .andExpect(jsonPath("$.items[0].isMustBuy").value(true));
    }

    @Test
    @DisplayName("수정은 보낸 값만 넘기고 바뀐 상품을 준다")
    void update_partialBody_passesOnlySentFields() throws Exception {
        given(
                        wishlistService.update(
                                42L, 1L, new WishlistUpdateRequest(null, null, "", true, null)))
                .willReturn(ITEM);

        update("{\"optionText\": \"\", \"isMustBuy\": true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    @Test
    @DisplayName("수정할 분류를 넘긴다")
    void update_category_isPassed() throws Exception {
        given(
                        wishlistService.update(
                                42L,
                                1L,
                                new WishlistUpdateRequest(
                                        null, null, null, null, ProductCategory.SHOES)))
                .willReturn(ITEM);

        update("{\"category\": \"SHOES\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }

    static Stream<String> invalidUpdates() {
        return Stream.of(
                "{\"category\": \"HAT\"}",
                "{\"category\": \"\"}",
                "{\"name\": \"  \"}",
                "{\"name\": \"%s\"}".formatted("가".repeat(201)),
                "{\"salePrice\": 0}",
                "{\"salePrice\": 100000001}",
                "{\"optionText\": \"%s\"}".formatted("가".repeat(51)),
                "{\"name\": \"가\\u0000\"}",
                "{\"name\": \"가\\ud83d\"}",
                "{\"optionText\": \"가\\u0000\"}",
                "{\"optionText\": \"가\\ude00\"}");
    }

    @ParameterizedTest
    @MethodSource("invalidUpdates")
    @DisplayName("수정 값이 틀리면 C001이고 바꾸지 않는다")
    void update_invalidValue_isRejected(String body) throws Exception {
        update(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("C001"));

        then(wishlistService).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("고칠 상품이 없으면 404(W001)다")
    void update_notFound_returnsNotFound() throws Exception {
        willThrow(new BusinessException(ErrorCode.WISHLIST_ITEM_NOT_FOUND))
                .given(wishlistService)
                .update(any(), any(), any());

        update("{\"isMustBuy\": true}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("W001"));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 30_000, 100_000_000})
    @DisplayName("가격 확인은 화면에서 본 판매가를 넘기고 상품을 준다")
    void confirmPrice_validPrice_returnsItem(int salePrice) throws Exception {
        given(wishlistService.confirmPrice(42L, 1L, salePrice)).willReturn(ITEM);

        confirmPrice(1, "{\"salePrice\": %d}".formatted(salePrice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.salePrice").value(49_000));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"salePrice\": null}",
                "{\"salePrice\": 0}",
                "{\"salePrice\": 100000001}"
            })
    @DisplayName("확인할 판매가가 없거나 범위를 벗어나면 salePrice의 C001이고 확인하지 않는다")
    void confirmPrice_invalidPrice_hasFieldError(String body) throws Exception {
        confirmPrice(1, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("salePrice"));

        then(wishlistService).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "{\"salePrice\": \"삼만원\"}", "{\"salePrice\": 3000000000}"})
    @DisplayName("확인 본문이 없거나 숫자로 읽을 수 없으면 C001이고 확인하지 않는다")
    void confirmPrice_unreadableBody_isRejected(String body) throws Exception {
        confirmPrice(1, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(wishlistService).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("가격을 확인할 상품이 없으면 404(W001), 번호가 숫자가 아니면 400(C001)이다")
    void confirmPrice_invalidItem_isRejected() throws Exception {
        given(wishlistService.confirmPrice(42L, 1L, 30_000))
                .willThrow(new BusinessException(ErrorCode.WISHLIST_ITEM_NOT_FOUND));

        confirmPrice(1, "{\"salePrice\": 30000}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("W001"));
        confirmPrice("abc", "{\"salePrice\": 30000}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));
    }

    @Test
    @DisplayName("쉼표로 나눈 번호들을 지우고 본문 없이 204를 준다")
    void delete_ids_returnsNoContent() throws Exception {
        perform(delete(PATH).param("ids", "1,2,3"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        then(wishlistService).should().delete(42L, List.of(1L, 2L, 3L));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?ids=1,abc"})
    @DisplayName("ids가 없거나 숫자가 아니면 C001이다")
    void delete_invalidIds_isRejected(String query) throws Exception {
        perform(delete(PATH + query))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(wishlistService).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("가격 기록은 약속한 필드만 주고 날짜는 yyyy-MM-dd다")
    void getPriceRecords_returnsContract() throws Exception {
        given(priceRecordService.getPriceRecords(42L, 1L))
                .willReturn(
                        new WishlistPriceRecordsResponse(
                                PriceReliability.SUFFICIENT,
                                4,
                                39_000,
                                LocalDate.parse("2026-11-02"),
                                "네이비",
                                66_000,
                                LocalDate.parse("2026-10-14"),
                                "블랙",
                                -54,
                                PriceLevel.EXPENSIVE,
                                new WishlistPriceRangeResponse(39_000, "네이비", 66_000, "블랙"),
                                true,
                                List.of(
                                        new WishlistPriceRecordResponse(
                                                LocalDate.parse("2026-12-16"),
                                                60_000,
                                                "블랙",
                                                11_000,
                                                true,
                                                false,
                                                false)),
                                new AppliedCartCouponResponse(
                                        CouponSource.EVENT,
                                        null,
                                        50_000,
                                        null,
                                        null,
                                        10,
                                        10_000,
                                        Instant.parse("2026-12-31T14:59:59Z"),
                                        Instant.parse("2026-12-25T03:00:00Z"))));

        perform(get(PATH + "/1/price-records"))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"reliability": "SUFFICIENT", "recordCount": 4,
                                         "lowestPrice": 39000, "lowestRecordedOn": "2026-11-02",
                                         "lowestColorName": "네이비",
                                         "highestPrice": 66000, "highestRecordedOn": "2026-10-14",
                                         "highestColorName": "블랙",
                                         "discountRate": -54,
                                         "priceLevel": "EXPENSIVE",
                                         "priceRange": {
                                           "lowestPrice": 39000, "lowestColorName": "네이비",
                                           "highestPrice": 66000, "highestColorName": "블랙"},
                                         "isOtherColorIncluded": true,
                                         "records": [{"recordedOn": "2026-12-16",
                                           "salePrice": 60000, "colorName": "블랙",
                                           "changeAmount": 11000, "isAddedDay": true,
                                           "isLowest": false, "isHighest": false}],
                                         "cartCoupon": {"source": "EVENT", "name": null,
                                           "minAmount": 50000, "minCount": null,
                                           "discountAmount": null, "discountRate": 10,
                                           "maxDiscountAmount": 10000,
                                           "validUntil": "2026-12-31T14:59:59Z",
                                           "collectedAt": "2026-12-25T03:00:00Z"}}""",
                                        JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("가격 기록을 볼 상품이 없으면 404(W001)다")
    void getPriceRecords_notFound_returnsNotFound() throws Exception {
        given(priceRecordService.getPriceRecords(42L, 1L))
                .willThrow(new BusinessException(ErrorCode.WISHLIST_ITEM_NOT_FOUND));

        perform(get(PATH + "/1/price-records"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("W001"));
    }

    static Stream<MockHttpServletRequestBuilder> allApis() {
        return Stream.of(
                get(PATH),
                get(PATH + "/1/price-records"),
                post(PATH + "/1/price-confirmation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"),
                post(PATH).contentType(MediaType.APPLICATION_JSON).content("{}"),
                patch(PATH + "/1").contentType(MediaType.APPLICATION_JSON).content("{}"),
                delete(PATH).param("ids", "1"));
    }

    @ParameterizedTest
    @MethodSource("allApis")
    @DisplayName("토큰이 없으면 모두 401(A001)이다")
    void allApis_withoutToken_areUnauthorized(MockHttpServletRequestBuilder request)
            throws Exception {
        mockMvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));

        then(wishlistService).shouldHaveNoInteractions();
    }

    private WishlistAddItemRequest addedItem() {
        ArgumentCaptor<WishlistAddRequest> request =
                ArgumentCaptor.forClass(WishlistAddRequest.class);
        then(wishlistService).should().add(eq(42L), request.capture());
        return request.getValue().items().getFirst();
    }

    private ResultActions add(String... items) throws Exception {
        return perform(
                post(PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\": [%s]}".formatted(String.join(",", items))));
    }

    private ResultActions update(String body) throws Exception {
        return perform(patch(PATH + "/1").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions confirmPrice(Object itemId, String body) throws Exception {
        return perform(
                post(PATH + "/" + itemId + "/price-confirmation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        String accessToken =
                new AccessTokenIssuer(jwtEncoder, Clock.systemUTC()).issue(42L).value();
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }
}
