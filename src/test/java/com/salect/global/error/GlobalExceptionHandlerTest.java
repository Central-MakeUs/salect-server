package com.salect.global.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 예외 종류별로 상태코드·code·응답 모양이 컨벤션대로 나가는지 검증한다. 보안 필터까지 함께 띄워 401·403 경로도 실제와 같게 확인한다. */
// 테스트 클래스 안의 중첩 클래스는 컴포넌트 스캔에서 빠지므로 컨트롤러도 @Import로 직접 등록한다
@WebMvcTest(GlobalExceptionHandlerTest.ErrorTestController.class)
@Import({
    GlobalExceptionHandlerTest.ErrorTestController.class,
    SecurityConfig.class,
    RestAuthEntryPoint.class,
    RestAccessDeniedHandler.class
})
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    private static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

    @Autowired private MockMvc mockMvc;

    @Nested
    @WithMockUser
    @DisplayName("인증된 요청")
    class Authenticated {

        @Test
        @DisplayName("BusinessException은 ErrorCode의 상태·코드·메시지로 내려간다")
        void businessException_thrown_returnsErrorCodeProblem() throws Exception {
            mockMvc.perform(get("/test/business"))
                    .andExpect(status().isNotFound())
                    .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                    .andExpect(jsonPath("$.code").value("C003"))
                    .andExpect(jsonPath("$.detail").value("요청한 리소스를 찾을 수 없습니다."))
                    .andExpect(jsonPath("$.instance").value("/test/business"));
        }

        @Test
        @DisplayName("보안 필터가 거부한 헤더 값은 400(C001)이고 값을 로그에 남기지 않는다")
        void rejectedHeaderValue_returnsBadRequest(CapturedOutput output) throws Exception {
            mockMvc.perform(get("/test/header").header("X-Test", "secret-value\u0095"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("C001"));

            assertThat(output.getAll()).doesNotContain("secret-value");
        }

        @Test
        @DisplayName("@Valid 본문 검증 실패는 400과 fieldErrors를 준다")
        void invalidBody_posted_returnsFieldErrors() throws Exception {
            mockMvc.perform(
                            post("/test/validation")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            """
                                    {"name": " ", "email": "not-an-email"}
                                    """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("C001"))
                    .andExpect(jsonPath("$.fieldErrors.length()").value(2))
                    .andExpect(
                            jsonPath("$.fieldErrors[?(@.field == 'email')].value")
                                    .value("not-an-email"))
                    // 이름은 가입 요청에서만 가린다
                    .andExpect(jsonPath("$.fieldErrors[?(@.field == 'name')].value").value(" "));
        }

        @Test
        @DisplayName("깨진 JSON 본문은 500이 아니라 400(C001)을 준다")
        void malformedJson_posted_returnsBadRequest() throws Exception {
            mockMvc.perform(
                            post("/test/validation")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{not json"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("C001"));
        }

        @Test
        @DisplayName("쿼리 파라미터 타입이 안 맞으면 400(C001)을 준다")
        void typeMismatch_requested_returnsBadRequest() throws Exception {
            mockMvc.perform(get("/test/type").param("id", "abc"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("C001"));
        }

        @Test
        @DisplayName("지원하지 않는 HTTP 메서드는 500이 아니라 405(C002)를 준다")
        void unsupportedMethod_requested_returnsMethodNotAllowed() throws Exception {
            mockMvc.perform(delete("/test/business"))
                    .andExpect(status().isMethodNotAllowed())
                    .andExpect(jsonPath("$.code").value("C002"))
                    .andExpect(jsonPath("$.detail").value("허용되지 않은 요청입니다."))
                    .andExpect(jsonPath("$.instance").value("/test/business"));
        }

        @Test
        @DisplayName("없는 경로는 404(C003) ProblemDetail을 준다")
        void unknownPath_requested_returnsNotFound() throws Exception {
            mockMvc.perform(get("/test/no-such-path"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("C003"));
        }

        @Test
        @DisplayName("지원하지 않는 Content-Type은 500이 아니라 415(C004)를 준다")
        void unsupportedMediaType_posted_returnsUnsupportedMediaType() throws Exception {
            mockMvc.perform(
                            post("/test/validation")
                                    .contentType(MediaType.TEXT_PLAIN)
                                    .content("hello"))
                    .andExpect(status().isUnsupportedMediaType())
                    .andExpect(jsonPath("$.code").value("C004"));
        }

        @Test
        @DisplayName("컨트롤러 안에서 터진 권한 거부는 403(A002)을 준다")
        void accessDenied_thrownInController_returnsForbidden() throws Exception {
            mockMvc.perform(get("/test/access-denied"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("A002"));
        }

        @Test
        @DisplayName("예상 못 한 예외는 내부 메시지를 숨기고 500(C999)을 준다")
        void unexpectedException_thrown_hidesInternalMessage() throws Exception {
            mockMvc.perform(get("/test/unexpected"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("C999"))
                    .andExpect(jsonPath("$.detail").value("서버 오류가 발생했습니다."));
        }
    }

    @Test
    @DisplayName("인증 없이 호출하면 필터 체인에서 401(A001) ProblemDetail을 준다")
    void request_withoutAuth_returnsUnauthorizedProblem() throws Exception {
        mockMvc.perform(get("/test/business"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("A001"));
    }

    @RestController
    @RequestMapping("/test")
    static class ErrorTestController {

        @GetMapping("/header")
        String header(@RequestHeader("X-Test") String value) {
            return value;
        }

        @GetMapping("/business")
        void business() {
            throw new BusinessException(ErrorCode.ENTITY_NOT_FOUND);
        }

        @PostMapping("/validation")
        void validation(@RequestBody @Valid SampleRequest request) {}

        @GetMapping("/type")
        void type(@RequestParam Long id) {}

        @GetMapping("/access-denied")
        void accessDenied() {
            throw new AccessDeniedException("denied");
        }

        @GetMapping("/unexpected")
        void unexpected() {
            throw new IllegalStateException("내부 구현 세부사항");
        }
    }

    record SampleRequest(@NotBlank String name, @Email String email) {}
}
