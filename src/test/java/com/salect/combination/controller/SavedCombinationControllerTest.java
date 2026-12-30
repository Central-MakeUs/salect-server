package com.salect.combination.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.service.AccessTokenIssuer;
import com.salect.combination.domain.CouponSource;
import com.salect.combination.domain.SavedCombinationKind;
import com.salect.combination.dto.AppliedCartCouponResponse;
import com.salect.combination.dto.CheaperCombinationResponse;
import com.salect.combination.dto.CombinationItemResponse;
import com.salect.combination.dto.SavedCombinationResponse;
import com.salect.combination.dto.SavedCombinationsResponse;
import com.salect.combination.service.CombinationPreviewService;
import com.salect.combination.service.CombinationService;
import com.salect.combination.service.SampleCombinationService;
import com.salect.combination.service.SavedCombinationResult;
import com.salect.combination.service.SavedCombinationService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import com.salect.wishlist.domain.ProductCategory;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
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

@WebMvcTest(CombinationController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
class SavedCombinationControllerTest {

    private static final String PATH = "/api/v1/combinations";
    private static final String ITEMS_PATH = PATH + "/7/items";
    private static final SavedCombinationResponse COMBINATION =
            new SavedCombinationResponse(
                    7L,
                    SavedCombinationKind.MAX_DISCOUNT,
                    Instant.parse("2026-12-20T03:00:00.987Z"),
                    300_000,
                    50_000_000_000L,
                    16_000,
                    -49_999_700_000L,
                    6_000,
                    10_000,
                    true,
                    new AppliedCartCouponResponse(
                            CouponSource.OWNED,
                            "생일 할인",
                            50_000,
                            null,
                            10_000,
                            null,
                            null,
                            Instant.parse("2026-12-31T14:59:59Z"),
                            null),
                    List.of(
                            new CombinationItemResponse(
                                    12L,
                                    null,
                                    "상품",
                                    ProductCategory.OUTER,
                                    159_000,
                                    null,
                                    149_000,
                                    true)),
                    null);
    private static final String COMBINATION_JSON =
            """
            {"id": 7, "kind": "MAX_DISCOUNT", "savedAt": "2026-12-20T03:00:00Z", "budget": 300000,
             "paymentAmount": 50000000000, "savedAmount": 16000, "remainingBudget": -49999700000,
             "gradeDiscountAmount": 6000,
             "cartCouponDiscountAmount": 10000, "isItemRemoved": true,
             "cartCoupon": {"source": "OWNED", "name": "생일 할인", "minAmount": 50000,
               "minCount": null, "discountAmount": 10000, "discountRate": null,
               "maxDiscountAmount": null, "validUntil": "2026-12-31T14:59:59Z", "collectedAt": null},
             "items": [{"wishlistItemId": 12, "brand": null, "name": "상품", "category": "OUTER",
               "salePrice": 159000, "couponPrice": null, "expectedPrice": 149000, "isMustBuy": true}],
             "cheaperCombination": null}
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @MockitoBean private CombinationService combinationService;
    @MockitoBean private CombinationPreviewService previewService;
    @MockitoBean private SampleCombinationService sampleService;
    @MockitoBean private SavedCombinationService savedCombinationService;

    @Test
    @DisplayName("새로 저장하면 201, 같은 조합을 다시 저장하면 200이고 조합의 모든 필드를 준다")
    void save_returnsCombination() throws Exception {
        given(
                        savedCombinationService.save(
                                42L, SavedCombinationKind.MAX_DISCOUNT, List.of(12L, 15L)))
                .willReturn(new SavedCombinationResult(COMBINATION, true))
                .willReturn(new SavedCombinationResult(COMBINATION, false));
        String body = "{\"kind\": \"MAX_DISCOUNT\", \"wishlistItemIds\": [12, 15]}";

        send(post(PATH), body)
                .andExpect(status().isCreated())
                .andExpect(content().json(COMBINATION_JSON, JsonCompareMode.STRICT));
        send(post(PATH), body)
                .andExpect(status().isOk())
                .andExpect(content().json(COMBINATION_JSON, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @EnumSource(SavedCombinationKind.class)
    @DisplayName("추천 조합의 kind와 CUSTOM을 모두 받는다")
    void save_everyKind_isAccepted(SavedCombinationKind kind) throws Exception {
        given(savedCombinationService.save(42L, kind, List.of(1L)))
                .willReturn(new SavedCombinationResult(COMBINATION, true));

        send(post(PATH), "{\"kind\": \"%s\", \"wishlistItemIds\": [1]}".formatted(kind))
                .andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "{}",
                "{\"wishlistItemIds\": [1]}",
                "{\"kind\": null, \"wishlistItemIds\": [1]}",
                "{\"kind\": \"OTHER\", \"wishlistItemIds\": [1]}",
                "{\"kind\": \"CUSTOM\"}",
                "{\"kind\": \"CUSTOM\", \"wishlistItemIds\": null}",
                "{\"kind\": \"CUSTOM\", \"wishlistItemIds\": []}",
                "{\"kind\": \"CUSTOM\", \"wishlistItemIds\": [1, null]}",
                "{\"kind\": \"CUSTOM\", \"wishlistItemIds\": [\"a\"]}"
            })
    @DisplayName("저장할 kind나 번호 목록이 잘못됐으면 400(C001)이다")
    void save_invalidBody_isBadRequest(String body) throws Exception {
        send(post(PATH), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(savedCombinationService).should(never()).save(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "{}",
                "{\"wishlistItemIds\": null}",
                "{\"wishlistItemIds\": []}",
                "{\"wishlistItemIds\": [1, null]}",
                "{\"wishlistItemIds\": [1], \"isCheaperCombination\": \"true\"}",
                "{\"wishlistItemIds\": [1], \"isCheaperCombination\": \"a\"}",
                "{\"wishlistItemIds\": [1], \"isCheaperCombination\": 1}",
                "{\"wishlistItemIds\": [1], \"isCheaperCombination\": {}}"
            })
    @DisplayName("바꿀 번호 목록이나 isCheaperCombination이 잘못됐으면 400(C001)이다")
    void changeItems_invalidBody_isBadRequest(String body) throws Exception {
        send(put(ITEMS_PATH), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));

        then(savedCombinationService)
                .should(never())
                .changeItems(any(), any(), any(), anyBoolean());
    }

    @Test
    @DisplayName("번호는 500개까지 받고, 같은 번호여도 보낸 개수로 센다")
    void moreThan500Ids_isBadRequest() throws Exception {
        given(savedCombinationService.save(any(), any(), any()))
                .willReturn(new SavedCombinationResult(COMBINATION, true));

        send(post(PATH), bodyWithIds(500)).andExpect(status().isCreated());
        send(put(ITEMS_PATH), bodyWithIds(500)).andExpect(status().isOk());

        for (MockHttpServletRequestBuilder request : List.of(post(PATH), put(ITEMS_PATH))) {
            send(request, bodyWithIds(501))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("C001"))
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("wishlistItemIds"));
        }
    }

    @Test
    @DisplayName("이미 10개면 409(B002), 위시리스트에 없는 번호면 404(W001)다")
    void save_rejected_returnsErrorCode() throws Exception {
        given(savedCombinationService.save(any(), any(), any()))
                .willThrow(new BusinessException(ErrorCode.SAVED_COMBINATION_LIMIT_EXCEEDED))
                .willThrow(new BusinessException(ErrorCode.WISHLIST_ITEM_NOT_FOUND));

        send(post(PATH), bodyWithIds(1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("B002"))
                .andExpect(jsonPath("$.detail").value("조합은 10개까지 저장할 수 있습니다."));
        send(post(PATH), bodyWithIds(1))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("W001"));
    }

    @Test
    @DisplayName("목록은 계산한 시각, 최대 개수, 조합을 준다")
    void getSavedCombinations_returnsAllFields() throws Exception {
        given(savedCombinationService.getCombinations(42L))
                .willReturn(
                        new SavedCombinationsResponse(
                                Instant.parse("2026-12-30T05:12:00Z"), 10, List.of(COMBINATION)));

        send(get(PATH))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"calculatedAt": "2026-12-30T05:12:00Z", "maxCount": 10,
                                         "combinations": [%s]}
                                        """
                                                .formatted(COMBINATION_JSON),
                                        JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("상품을 바꾸면 200과 조합을 주고, 없는 조합이면 404(B001)다")
    void changeItems_returnsCombinationOrNotFound() throws Exception {
        given(savedCombinationService.changeItems(42L, 7L, List.of(1L), false))
                .willReturn(COMBINATION)
                .willThrow(new BusinessException(ErrorCode.SAVED_COMBINATION_NOT_FOUND));

        send(put(ITEMS_PATH), bodyWithIds(1))
                .andExpect(status().isOk())
                .andExpect(content().json(COMBINATION_JSON, JsonCompareMode.STRICT));
        send(put(ITEMS_PATH), bodyWithIds(1))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("B001"))
                .andExpect(jsonPath("$.detail").value("저장한 조합을 찾을 수 없습니다."));
    }

    @ParameterizedTest
    @CsvSource({
        "'', false",
        "', \"isCheaperCombination\": null', false",
        "', \"isCheaperCombination\": false', false",
        "', \"isCheaperCombination\": true', true"
    })
    @DisplayName("isCheaperCombination을 보내지 않거나 null이면 false로 본다")
    void changeItems_isCheaperCombination_isOptional(String field, boolean expected)
            throws Exception {
        send(put(ITEMS_PATH), "{\"wishlistItemIds\": [1]%s}".formatted(field))
                .andExpect(status().isOk());

        then(savedCombinationService).should().changeItems(42L, 7L, List.of(1L), expected);
    }

    @Test
    @DisplayName("더 싼 조합이 있으면 cheaperCombination의 모든 필드를 준다")
    void getSavedCombinations_withCheaper_returnsAllFields() throws Exception {
        SavedCombinationResponse withCheaper =
                new SavedCombinationResponse(
                        7L,
                        SavedCombinationKind.MAX_COUNT,
                        Instant.parse("2026-12-20T03:00:00Z"),
                        300_000,
                        159_000,
                        0,
                        141_000L,
                        0,
                        0,
                        false,
                        null,
                        COMBINATION.items(),
                        new CheaperCombinationResponse(
                                149_000,
                                10_000,
                                151_000,
                                4_000,
                                6_000,
                                COMBINATION.cartCoupon(),
                                COMBINATION.items()));
        given(savedCombinationService.getCombinations(42L))
                .willReturn(
                        new SavedCombinationsResponse(
                                Instant.parse("2026-12-30T05:12:00Z"), 10, List.of(withCheaper)));

        send(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.combinations[0].cheaperCombination.length()").value(7))
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"combinations": [{"cheaperCombination":
                                          {"paymentAmount": 149000, "savedAmount": 10000,
                                           "remainingBudget": 151000, "gradeDiscountAmount": 4000,
                                           "cartCouponDiscountAmount": 6000,
                                           "cartCoupon": {"source": "OWNED", "name": "생일 할인"},
                                           "items": [{"wishlistItemId": 12,
                                                      "expectedPrice": 149000}]}}]}
                                        """));
    }

    @Test
    @DisplayName("지우면 본문 없이 204다")
    void delete_returnsNoContent() throws Exception {
        send(delete(PATH + "/7")).andExpect(status().isNoContent()).andExpect(content().string(""));

        then(savedCombinationService).should().delete(42L, 7L);
    }

    @Test
    @DisplayName("토큰이 없으면 모두 401(A001)이다")
    void withoutToken_isUnauthorized() throws Exception {
        for (MockHttpServletRequestBuilder request :
                List.of(post(PATH), get(PATH), put(ITEMS_PATH), delete(PATH + "/7"))) {
            mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(bodyWithIds(1)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("A001"));
        }
        then(savedCombinationService).shouldHaveNoInteractions();
    }

    /** 상품을 바꾸는 요청은 kind를 보지 않으므로 같은 본문을 쓴다. */
    private static String bodyWithIds(int count) {
        return "{\"kind\": \"CUSTOM\", \"wishlistItemIds\": %s}"
                .formatted(Collections.nCopies(count, 1));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body)
            throws Exception {
        return send(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        String token = new AccessTokenIssuer(jwtEncoder, Clock.systemUTC()).issue(42L).value();
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }
}
