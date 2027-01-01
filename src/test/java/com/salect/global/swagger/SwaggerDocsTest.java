package com.salect.global.swagger;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.TestcontainersConfiguration;
import com.salect.global.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 테스트용 컨트롤러 + Docs 인터페이스로 실제 생성된 /v3/api-docs를 검증한다. springdoc 자동 설정이 필요해 슬라이스가 아닌 @SpringBootTest로
 * 띄운다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, SwaggerDocsTest.DocsTestController.class})
class SwaggerDocsTest {

    private static final String ITEM_GET = "$.paths['/api/v1/docs-test/{id}'].get";
    private static final String PUBLIC_GET = "$.paths['/api/v1/docs-test/public'].get";
    private static final String PROBLEM_JSON = "content['application/problem+json']";

    @Autowired private MockMvc mockMvc;

    @Test
    @DisplayName("Swagger UI와 API 문서는 local·dev에서 인증 없이 열린다")
    void swaggerPaths_withoutAuth_areOpen() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("서버가 정하는 isColorGuessed는 요청 문서에 나오지 않는다")
    void itemRequests_colorGuessed_isHidden() throws Exception {
        for (String request : List.of("WishlistAddItemRequest", "SampleCombinationItemRequest")) {
            String properties = "$.components.schemas." + request + ".properties";
            mockMvc.perform(get("/v3/api-docs"))
                    .andExpect(jsonPath(properties + ".name").exists())
                    .andExpect(jsonPath(properties + ".isColorGuessed").doesNotExist());
        }
    }

    @Test
    @DisplayName("Docs 인터페이스의 @Operation이 컨트롤러 문서에 반영된다")
    void docsInterface_annotations_areApplied() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(ITEM_GET + ".summary").value("테스트 단건 조회"))
                .andExpect(jsonPath(ITEM_GET + ".tags[0]").value("DocsTest"));
    }

    @Test
    @DisplayName("@ApiErrorCodes에 적은 코드가 상태코드별 ProblemDetail 예시로 붙는다")
    void apiErrorCodes_declared_becomeProblemExamples() throws Exception {
        String notFound = ITEM_GET + ".responses['404']." + PROBLEM_JSON + ".examples.C003.value";
        String badRequest = ITEM_GET + ".responses['400']." + PROBLEM_JSON + ".examples.C001.value";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(notFound + ".code").value("C003"))
                .andExpect(jsonPath(notFound + ".status").value(404))
                .andExpect(jsonPath(notFound + ".detail").value("요청한 리소스를 찾을 수 없습니다."))
                .andExpect(jsonPath(badRequest + ".fieldErrors[0].field").value("email"));
    }

    @Test
    @DisplayName("인증이 필요한 API에는 401(A001) 예시가 자동으로 붙는다")
    void protectedApi_documented_hasUnauthorizedExample() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(
                        jsonPath(
                                        ITEM_GET
                                                + ".responses['401']."
                                                + PROBLEM_JSON
                                                + ".examples.A001.value.code")
                                .value("A001"));
    }

    @Test
    @DisplayName("인증이 필요한 API에는 토큰 만료 401(A003) 예시도 자동으로 붙는다")
    void protectedApi_documented_hasExpiredTokenExample() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(
                        jsonPath(
                                        ITEM_GET
                                                + ".responses['401']."
                                                + PROBLEM_JSON
                                                + ".examples.A003.value.code")
                                .value("A003"));
    }

    @Test
    @DisplayName("@SecurityRequirements()로 공개 표시한 API에는 401이 붙지 않는다")
    void publicApi_documented_hasNoUnauthorizedResponse() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(PUBLIC_GET + ".responses").value(not(hasKey("401"))))
                .andExpect(jsonPath(PUBLIC_GET + ".security").isEmpty());
    }

    @Test
    @DisplayName("로그인 응답의 signupToken과 tokens는 null일 수 있다고 표시된다")
    void loginResponse_exclusiveFields_areNullable() throws Exception {
        String properties = "$.components.schemas.SocialLoginResponse.properties";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(
                        jsonPath(properties + ".signupToken.type")
                                .value(containsInAnyOrder("string", "null")))
                .andExpect(jsonPath(properties + ".tokens['$ref']").doesNotExist())
                .andExpect(
                        jsonPath(properties + ".tokens.oneOf[0]['$ref']")
                                .value("#/components/schemas/TokenResponse"))
                .andExpect(jsonPath(properties + ".tokens.oneOf[1].type").value("null"));
    }

    // 메서드 이름이 겹치면 springdoc이 _1을 붙이는데, 새 API가 아니라 배포된 API에 붙을 수도 있다
    @Test
    @DisplayName("컨트롤러 메서드 이름이 서로 겹치지 않아 operationId에 번호가 붙지 않는다")
    void operationIds_allControllers_haveNoNumberSuffix() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(
                        jsonPath("$.paths.*.*.operationId")
                                .value(everyItem(not(matchesPattern(".*_\\d+")))));
    }

    @Tag(name = "DocsTest", description = "Swagger 설정 검증용")
    interface DocsTestApiDocs {

        @Operation(summary = "테스트 단건 조회")
        @ApiErrorCodes({ErrorCode.ENTITY_NOT_FOUND, ErrorCode.INVALID_INPUT_VALUE})
        String getItem(Long id);

        @Operation(summary = "공개 API")
        @SecurityRequirements
        String getPublic();
    }

    @RestController
    static class DocsTestController implements DocsTestApiDocs {

        @Override
        @GetMapping("/api/v1/docs-test/{id}")
        public String getItem(@PathVariable Long id) {
            return "item";
        }

        @Override
        @GetMapping("/api/v1/docs-test/public")
        public String getPublic() {
            return "public";
        }
    }
}
