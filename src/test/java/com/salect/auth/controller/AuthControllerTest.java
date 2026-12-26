package com.salect.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.salect.auth.domain.SocialProvider;
import com.salect.auth.dto.DemoLoginRequest;
import com.salect.auth.dto.LogoutRequest;
import com.salect.auth.dto.SignupRequest;
import com.salect.auth.dto.SocialLoginRequest;
import com.salect.auth.dto.SocialLoginResponse;
import com.salect.auth.dto.TokenResponse;
import com.salect.auth.service.AccessTokenIssuer;
import com.salect.auth.service.DemoLoginService;
import com.salect.auth.service.LogoutService;
import com.salect.auth.service.SignupService;
import com.salect.auth.service.SocialLoginService;
import com.salect.auth.service.TokenService;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import com.salect.global.security.RestAccessDeniedHandler;
import com.salect.global.security.RestAuthEntryPoint;
import com.salect.global.security.SecurityConfig;
import com.salect.terms.domain.TermsType;
import com.salect.terms.dto.TermsAgreementRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, RestAuthEntryPoint.class, RestAccessDeniedHandler.class})
@ExtendWith(OutputCaptureExtension.class)
class AuthControllerTest {

    private static final TokenResponse TOKENS =
            new TokenResponse(
                    "access",
                    Instant.parse("2026-12-22T05:42:00.999Z"),
                    "refresh",
                    Instant.parse("2027-02-20T05:12:00Z"));
    private static final String TOKENS_JSON =
            """
            {"accessToken": "access", "accessTokenExpiresAt": "2026-12-22T05:42:00Z",
             "refreshToken": "refresh", "refreshTokenExpiresAt": "2027-02-20T05:12:00Z"}
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtEncoder jwtEncoder;
    @MockitoBean private SocialLoginService socialLoginService;
    @MockitoBean private SignupService signupService;
    @MockitoBean private TokenService tokenService;
    @MockitoBean private LogoutService logoutService;
    @MockitoBean private DemoLoginService demoLoginService;

    @Test
    @DisplayName("기존 회원이 로그인하면 토큰을 주고 signupToken은 null이다")
    void login_existingUser_returnsTokens() throws Exception {
        given(
                        socialLoginService.login(
                                new SocialLoginRequest(SocialProvider.KAKAO, "id-token", "n")))
                .willReturn(SocialLoginResponse.loggedIn(TOKENS));

        mockMvc.perform(
                        json(
                                "/api/v1/auth/social/login",
                                """
                                {"provider": "KAKAO", "idToken": "id-token", "nonce": "n"}
                                """))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"status": "LOGGED_IN", "signupToken": null, "tokens": %s}
                                        """
                                                .formatted(TOKENS_JSON),
                                        JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("신규 사용자가 로그인하면 signupToken을 주고 tokens는 null이다")
    void login_newUser_returnsSignupToken() throws Exception {
        given(socialLoginService.login(any()))
                .willReturn(SocialLoginResponse.signupRequired("signup"));

        mockMvc.perform(
                        json(
                                "/api/v1/auth/social/login",
                                """
                                {"provider": "KAKAO", "idToken": "id-token", "nonce": "n"}
                                """))
                .andExpect(status().isOk())
                .andExpect(
                        content()
                                .json(
                                        """
                                        {"status": "SIGNUP_REQUIRED", "signupToken": "signup",
                                         "tokens": null}
                                        """,
                                        JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"idToken\": \"t\", \"nonce\": \"n\"}",
                "{\"provider\": \"UNKNOWN\", \"idToken\": \"t\", \"nonce\": \"n\"}",
                "{\"provider\": \"KAKAO\", \"idToken\": \" \", \"nonce\": \"n\"}",
                "{\"provider\": \"KAKAO\", \"idToken\": \"t\"}"
            })
    @DisplayName("로그인 요청에 빠진 값이나 모르는 제공자가 있으면 400(C001)이다")
    void login_invalidBody_returnsBadRequest(String body) throws Exception {
        assertBadRequest(json("/api/v1/auth/social/login", body));
    }

    @Test
    @DisplayName("약관에 동의하고 가입하면 201과 토큰을 준다")
    void signup_validRequest_returnsCreated() throws Exception {
        given(
                        signupService.signup(
                                new SignupRequest(
                                        "signup",
                                        List.of(new TermsAgreementRequest(TermsType.SERVICE, "1")),
                                        null)))
                .willReturn(TOKENS);

        mockMvc.perform(
                        json(
                                "/api/v1/auth/signup",
                                """
                                {"signupToken": "signup",
                                 "agreements": [{"type": "SERVICE", "version": "1"}]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(content().json(TOKENS_JSON, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"agreements\": []}",
                "{\"signupToken\": \"s\"}",
                "{\"signupToken\": \"s\", \"agreements\": [null]}",
                "{\"signupToken\": \"s\", \"agreements\": [{\"type\": \"SERVICE\"}]}",
                "{\"signupToken\": \"s\", \"agreements\": [{\"type\": \"NOPE\", \"version\": \"1\"}]}"
            })
    @DisplayName("가입 요청의 형식이 잘못되면 400(C001)이다")
    void signup_invalidBody_returnsBadRequest(String body) throws Exception {
        assertBadRequest(json("/api/v1/auth/signup", body));
    }

    @Test
    @DisplayName("동의한 약관은 20개까지 받는다")
    void signup_twentyAgreements_isAccepted() throws Exception {
        given(signupService.signup(any())).willReturn(TOKENS);

        mockMvc.perform(json("/api/v1/auth/signup", signupBody("s", 20)))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("동의한 약관이 20개를 넘으면 fieldErrors 없이 400(C001)이고, 응답과 로그에 signupToken이 나오지 않는다")
    void signup_tooManyAgreements_returnsBadRequest(CapturedOutput output) throws Exception {
        String response =
                mockMvc.perform(json("/api/v1/auth/signup", signupBody("Zq7Token", 21)))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("C001"))
                        .andExpect(jsonPath("$.fieldErrors").doesNotExist())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertThat(response).doesNotContain("Zq7Token");
        assertThat(output.getAll()).doesNotContain("Zq7Token");
        then(signupService).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @EnumSource(
            value = ErrorCode.class,
            names = {"INVALID_SIGNUP_TOKEN", "TERMS_NOT_AGREED", "ALREADY_REGISTERED"})
    @DisplayName("가입 실패는 원인별 상태와 코드로 내려간다")
    void signup_rejected_returnsErrorCode(ErrorCode errorCode) throws Exception {
        given(signupService.signup(any())).willThrow(new BusinessException(errorCode));
        int expectedStatus =
                switch (errorCode) {
                    case INVALID_SIGNUP_TOKEN -> 401;
                    case TERMS_NOT_AGREED -> 400;
                    default -> 409;
                };
        String expectedCode =
                switch (errorCode) {
                    case INVALID_SIGNUP_TOKEN -> "A006";
                    case TERMS_NOT_AGREED -> "U001";
                    default -> "U002";
                };

        mockMvc.perform(json("/api/v1/auth/signup", "{\"signupToken\": \"s\", \"agreements\": []}"))
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.code").value(expectedCode));
    }

    @Test
    @DisplayName("Refresh Token으로 새 토큰을 받는다")
    void refresh_validToken_returnsTokens() throws Exception {
        given(tokenService.refresh("old")).willReturn(TOKENS);

        mockMvc.perform(json("/api/v1/auth/refresh", "{\"refreshToken\": \"old\"}"))
                .andExpect(status().isOk())
                .andExpect(content().json(TOKENS_JSON, JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("재발급 요청에 토큰이 없으면 400(C001)이다")
    void refresh_blankToken_returnsBadRequest() throws Exception {
        assertBadRequest(json("/api/v1/auth/refresh", "{\"refreshToken\": \"\"}"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"refreshToken\": \"mine\"}",
                "{\"refreshToken\": \"mine\", \"fid\": null}"
            })
    @DisplayName("로그아웃은 인증된 회원 번호로 처리하고 204를 준다. fid는 없어도 된다")
    void logout_withoutFid_returnsNoContent(String body) throws Exception {
        mockMvc.perform(logout(body)).andExpect(status().isNoContent());

        then(logoutService).should().logout(42L, "mine", null);
    }

    @Test
    @DisplayName("로그아웃에 fid를 보내면 함께 넘긴다")
    void logout_withFid_passesFid() throws Exception {
        mockMvc.perform(logout("{\"refreshToken\": \"mine\", \"fid\": \"c-A_9\"}"))
                .andExpect(status().isNoContent());

        then(logoutService).should().logout(42L, "mine", "c-A_9");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"fid\": \"phone\"}",
                "{\"refreshToken\": \"mine\", \"fid\": \"\"}",
                "{\"refreshToken\": \"mine\", \"fid\": \"a:b\"}",
                "{\"refreshToken\": \"mine\", \"fid\": 123}",
                "{\"refreshToken\": \"mine\", \"fid\": true}"
            })
    @DisplayName("로그아웃 요청에 토큰이 없거나 fid 형식이 틀리면 400(C001)이고 로그아웃하지 않는다")
    void logout_invalid_returnsBadRequest(String body) throws Exception {
        assertBadRequest(logout(body));

        then(logoutService).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("재발급은 fid를 검사하지 않는다")
    void refresh_withFid_ignoresIt() throws Exception {
        given(tokenService.refresh("old")).willReturn(TOKENS);

        mockMvc.perform(json("/api/v1/auth/refresh", "{\"refreshToken\": \"old\", \"fid\": 1}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("로그아웃 요청을 글자로 바꿔도 토큰과 fid가 나오지 않는다")
    void logoutRequest_toString_isMasked() {
        assertThat(new LogoutRequest("secret-token", "secret-fid").toString())
                .doesNotContain("secret");
    }

    @Test
    @DisplayName("Access Token 없이 로그아웃하면 401(A001)이다")
    void logout_withoutAuth_returnsUnauthorized() throws Exception {
        mockMvc.perform(json("/api/v1/auth/logout", "{\"refreshToken\": \"mine\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    @Test
    @DisplayName("데모 계정으로 로그인하면 토큰을 준다. 만료된 Access Token이 붙어 있어도 된다")
    void demoLogin_expiredAccessToken_returnsTokens() throws Exception {
        given(demoLoginService.login(new DemoLoginRequest("reviewer", "password")))
                .willReturn(TOKENS);
        Clock past = Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        String expired = new AccessTokenIssuer(jwtEncoder, past).issue(42L).value();

        mockMvc.perform(
                        demoLogin("reviewer", "password")
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
                .andExpect(status().isOk())
                .andExpect(content().json(TOKENS_JSON, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @CsvSource({
        "INVALID_DEMO_CREDENTIALS, 401, A008",
        "DEMO_LOGIN_LOCKED, 429, A009",
        "ENTITY_NOT_FOUND, 404, C003"
    })
    @DisplayName("데모 로그인 실패는 원인별 상태와 코드로 내려간다")
    void demoLogin_rejected_returnsErrorCode(
            ErrorCode errorCode, int expectedStatus, String expectedCode) throws Exception {
        given(demoLoginService.login(any())).willThrow(new BusinessException(errorCode));

        mockMvc.perform(demoLogin("reviewer", "password"))
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.code").value(expectedCode));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"password\": \"p\"}",
                "{\"loginId\": \"id\"}",
                "{\"loginId\": \" \", \"password\": \"p\"}",
                "{\"loginId\": \"id\", \"password\": \"\"}"
            })
    @DisplayName("데모 로그인 요청에 빠진 값이 있으면 400(C001)이다")
    void demoLogin_missingValue_returnsBadRequest(String body) throws Exception {
        assertBadRequest(json("/api/v1/auth/demo/login", body));
    }

    @Test
    @DisplayName("데모 로그인의 아이디와 비밀번호는 100자까지 받는다")
    void demoLogin_longestValues_areAccepted() throws Exception {
        given(demoLoginService.login(any())).willReturn(TOKENS);

        mockMvc.perform(demoLogin("i".repeat(100), "p".repeat(100))).andExpect(status().isOk());
        assertBadRequest(demoLogin("i".repeat(101), "p"));
    }

    @Test
    @DisplayName("비밀번호가 너무 길면 400(C001)이고, 응답과 로그에 비밀번호가 나오지 않는다")
    void demoLogin_tooLongPassword_isNotExposed(CapturedOutput output) throws Exception {
        String password = "Zq7".repeat(34);

        String response =
                mockMvc.perform(demoLogin("reviewer", password))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("C001"))
                        .andExpect(jsonPath("$.fieldErrors[0].field").value("password"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertThat(response).doesNotContain(password);
        assertThat(output.getAll()).doesNotContain(password);
        assertThat(new DemoLoginRequest("reviewer", password).toString()).doesNotContain(password);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\\u0000", "\\ud800", "TOO_LONG"})
    @DisplayName("이름이 틀리면 fieldErrors에 name이 나오지만, 응답과 로그에 이름은 나오지 않는다")
    void signup_invalidName_isNotExposed(String suffix, CapturedOutput output) throws Exception {
        String name = "Zq7Name";
        String invalid = name + suffix.replace("TOO_LONG", "가".repeat(100));

        String response =
                mockMvc.perform(
                                json(
                                        "/api/v1/auth/signup",
                                        "{\"signupToken\": \"s\", \"agreements\": [], \"name\": \"%s\"}"
                                                .formatted(invalid)))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("C001"))
                        .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                        .andExpect(jsonPath("$.fieldErrors[0].field").value("name"))
                        .andExpect(jsonPath("$.fieldErrors[0].value").value("***"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();

        assertThat(response).doesNotContain(name);
        assertThat(output.getAll()).doesNotContain(name);
        then(signupService).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("가입 요청을 글자로 바꿔도 signupToken과 이름이 나오지 않는다")
    void signupRequest_toString_isMasked() {
        assertThat(new SignupRequest("secret-token", List.of(), "secret-name").toString())
                .doesNotContain("secret");
    }

    private static String signupBody(String signupToken, int agreementCount) {
        String agreements =
                String.join(
                        ", ",
                        Collections.nCopies(
                                agreementCount, "{\"type\": \"SERVICE\", \"version\": \"1\"}"));
        return "{\"signupToken\": \"%s\", \"agreements\": [%s]}".formatted(signupToken, agreements);
    }

    private MockHttpServletRequestBuilder logout(String body) {
        String accessToken =
                new AccessTokenIssuer(jwtEncoder, Clock.systemUTC()).issue(42L).value();
        return json("/api/v1/auth/logout", body)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
    }

    private static MockHttpServletRequestBuilder demoLogin(String loginId, String password) {
        return json(
                "/api/v1/auth/demo/login",
                "{\"loginId\": \"%s\", \"password\": \"%s\"}".formatted(loginId, password));
    }

    private void assertBadRequest(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C001"));
    }

    private static MockHttpServletRequestBuilder json(String path, String body) {
        return post(path).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
