package com.salect.purchase.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.service.AccessTokenIssuer;
import com.salect.combination.domain.SavedCombinationKind;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import com.salect.purchase.domain.PurchaseAnswer;
import com.salect.purchase.dto.PurchaseItemResponse;
import com.salect.purchase.dto.PurchaseResponse;
import com.salect.purchase.dto.PurchaseUpdateRequest;
import com.salect.purchase.dto.PurchasesResponse;
import com.salect.purchase.service.PurchaseResult;
import com.salect.purchase.service.PurchaseService;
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

@WebMvcTest(PurchaseController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
class PurchaseControllerTest {

    private static final String PATH = "/api/v1/purchases";
    private static final PurchaseResponse PURCHASE =
            new PurchaseResponse(
                    7L,
                    SavedCombinationKind.MAX_DISCOUNT,
                    null,
                    50_000_000_000L,
                    16_000,
                    Instant.parse("2026-12-30T03:00:00.987Z"),
                    PurchaseAnswer.DIFFERENT,
                    Instant.parse("2026-12-31T03:00:00.987Z"),
                    true,
                    List.of(
                            new PurchaseItemResponse(
                                    null,
                                    null,
                                    "상품",
                                    ProductCategory.OUTER,
                                    159_000,
                                    null,
                                    149_000,
                                    true)));
    private static final String PURCHASE_JSON =
            """
            {"id": 7, "kind": "MAX_DISCOUNT", "budget": null, "paymentAmount": 50000000000,
             "savedAmount": 16000, "wentAt": "2026-12-30T03:00:00Z", "answer": "DIFFERENT",
             "answeredAt": "2026-12-31T03:00:00Z", "isPromptHidden": true,
             "items": [{"wishlistItemId": null, "brand": null, "name": "상품", "category": "OUTER",
               "salePrice": 159000, "couponPrice": null, "expectedPrice": 149000,
               "isMustBuy": true}]}
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @MockitoBean private PurchaseService purchaseService;

    @Test
    @DisplayName("새로 기록하면 201, 답하지 않은 같은 기록이 있으면 200이고 모든 필드를 준다")
    void create_returnsPurchase() throws Exception {
        given(purchaseService.save(42L, SavedCombinationKind.MAX_DISCOUNT, List.of(12L, 15L)))
                .willReturn(new PurchaseResult(PURCHASE, true))
                .willReturn(new PurchaseResult(PURCHASE, false));
        String body = "{\"kind\": \"MAX_DISCOUNT\", \"wishlistItemIds\": [12, 15]}";

        send(post(PATH), body)
                .andExpect(status().isCreated())
                .andExpect(content().json(PURCHASE_JSON, JsonCompareMode.STRICT));
        send(post(PATH), body)
                .andExpect(status().isOk())
                .andExpect(content().json(PURCHASE_JSON, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "{}",
                "{\"wishlistItemIds\": [1]}",
                "{\"kind\": \"OTHER\", \"wishlistItemIds\": [1]}",
                "{\"kind\": \"\", \"wishlistItemIds\": [1]}",
                "{\"kind\": \"0\", \"wishlistItemIds\": [1]}",
                "{\"kind\": 0, \"wishlistItemIds\": [1]}",
                "{\"kind\": true, \"wishlistItemIds\": [1]}",
                "{\"kind\": \"CUSTOM\"}",
                "{\"kind\": \"CUSTOM\", \"wishlistItemIds\": []}",
                "{\"kind\": \"CUSTOM\", \"wishlistItemIds\": [1, null]}",
                "{\"kind\": \"CUSTOM\", \"wishlistItemIds\": [\"a\"]}"
            })
    @DisplayName("기록할 kind나 번호 목록이 잘못됐으면 400(C001)이다")
    void create_invalidBody_isBadRequest(String body) throws Exception {
        expectInvalid(send(post(PATH), body));
    }

    @ParameterizedTest
    @EnumSource(SavedCombinationKind.class)
    @DisplayName("추천 조합의 kind와 CUSTOM을 모두 이름으로 받는다")
    void create_everyKind_isAccepted(SavedCombinationKind kind) throws Exception {
        given(purchaseService.save(42L, kind, List.of(1L)))
                .willReturn(new PurchaseResult(PURCHASE, true));

        send(post(PATH), "{\"kind\": \"%s\", \"wishlistItemIds\": [1]}".formatted(kind))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("번호는 500개까지 받고, 같은 번호여도 보낸 개수로 센다")
    void create_moreThan500Ids_isBadRequest() throws Exception {
        given(purchaseService.save(any(), any(), any()))
                .willReturn(new PurchaseResult(PURCHASE, true));

        send(post(PATH), bodyWithIds(500)).andExpect(status().isCreated());
        send(post(PATH), bodyWithIds(501))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("wishlistItemIds"));
    }

    @Test
    @DisplayName("위시리스트에 없는 번호면 404(W001)다")
    void create_unknownItem_isNotFound() throws Exception {
        given(purchaseService.save(any(), any(), any()))
                .willThrow(new BusinessException(ErrorCode.WISHLIST_ITEM_NOT_FOUND));

        send(post(PATH), bodyWithIds(1))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("W001"));
    }

    @Test
    @DisplayName("목록은 purchases 하나에 담아 준다")
    void getPurchases_returnsAllFields() throws Exception {
        given(purchaseService.getUnanswered(42L))
                .willReturn(new PurchasesResponse(List.of(PURCHASE)));

        send(get(PATH))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        "{\"purchases\": [%s]}".formatted(PURCHASE_JSON),
                                        JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @EnumSource(PurchaseAnswer.class)
    @DisplayName("답을 보내면 200과 기록을 준다")
    void update_answer_returnsPurchase(PurchaseAnswer answer) throws Exception {
        given(purchaseService.update(42L, 7L, new PurchaseUpdateRequest(answer, null)))
                .willReturn(PURCHASE);

        send(patch(PATH + "/7"), "{\"answer\": \"%s\"}".formatted(answer))
                .andExpect(status().isOk())
                .andExpect(content().json(PURCHASE_JSON, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"isPromptHidden\": true}",
                "{\"answer\": null, \"isPromptHidden\": true}"
            })
    @DisplayName("다시 보지 않기를 보내면 200과 기록을 준다")
    void update_hidePrompt_returnsPurchase(String body) throws Exception {
        given(purchaseService.update(42L, 7L, new PurchaseUpdateRequest(null, true)))
                .willReturn(PURCHASE);

        send(patch(PATH + "/7"), body)
                .andExpect(status().isOk())
                .andExpect(content().json(PURCHASE_JSON, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "null",
                "{}",
                "{\"answer\": null, \"isPromptHidden\": null}",
                "{\"answer\": \"AS_PLANNED\", \"isPromptHidden\": true}",
                "{\"answer\": \"AS_PLANNED\", \"isPromptHidden\": false}",
                "{\"isPromptHidden\": false}",
                "{\"isPromptHidden\": \"true\"}",
                "{\"isPromptHidden\": 1}",
                "{\"answer\": \"NOT_YET\"}",
                "{\"answer\": \"\"}",
                "{\"answer\": \"0\"}",
                "{\"answer\": 0}",
                "{\"answer\": true}"
            })
    @DisplayName("답과 다시 보지 않기가 둘 다 없거나 둘 다 있거나, 정해진 값이 아니면 400(C001)이다")
    void update_invalidBody_isBadRequest(String body) throws Exception {
        expectInvalid(send(patch(PATH + "/7"), body));
    }

    @ParameterizedTest
    @CsvSource({"{}, answer", "{\"isPromptHidden\": false}, isPromptHidden"})
    @DisplayName("어느 필드가 잘못됐는지 알려 준다")
    void update_invalidBody_hasFieldError(String body, String field) throws Exception {
        send(patch(PATH + "/7"), body)
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
    }

    @Test
    @DisplayName("없는 기록이면 404(G001), 번호가 숫자가 아니면 400(C001)이다")
    void update_unknownPurchase_isNotFound() throws Exception {
        given(purchaseService.update(any(), any(), any()))
                .willThrow(new BusinessException(ErrorCode.PURCHASE_NOT_FOUND));

        send(patch(PATH + "/7"), "{\"answer\": \"DIFFERENT\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("G001"))
                .andExpect(jsonPath("$.detail").value("구매 기록을 찾을 수 없습니다."));
        send(patch(PATH + "/abc"), "{\"answer\": \"DIFFERENT\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));
    }

    @Test
    @DisplayName("토큰이 없으면 모두 401(A001)이다")
    void withoutToken_isUnauthorized() throws Exception {
        for (MockHttpServletRequestBuilder request :
                List.of(post(PATH), get(PATH), patch(PATH + "/7"))) {
            mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(bodyWithIds(1)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("A001"));
        }
        then(purchaseService).shouldHaveNoInteractions();
    }

    private void expectInvalid(ResultActions response) throws Exception {
        response.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("C001"));
        then(purchaseService).shouldHaveNoInteractions();
    }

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
