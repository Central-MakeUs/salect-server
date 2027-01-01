package com.salect.appversion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 앱 버전 안내의 등록과 공개 조회를 HTTP 요청부터 실제 PostgreSQL까지 이어서 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@TestPropertySource(
        properties = {
            "salect.admin.token=" + AppVersionFlowTest.ADMIN_TOKEN,
            "salect.job.token=" + AppVersionFlowTest.JOB_TOKEN
        })
@Sql(statements = "truncate app_versions restart identity")
@ExtendWith(OutputCaptureExtension.class)
class AppVersionFlowTest {

    static final String ADMIN_TOKEN = "test-admin-token";
    static final String JOB_TOKEN = "test-job-token";

    private static final String PUBLIC_PATH = "/api/v1/app-versions/{platform}";
    private static final String ADMIN_PATH = "/internal/admin/app-versions/{platform}";
    private static final String STORE_URL = "https://store.example.com/app?id=1";
    private static final String NOT_REGISTERED =
            """
            {"minimumVersion": null, "latestVersion": null, "storeUrl": null}""";

    @Autowired private MockMvc mockMvc;
    @Autowired private AccessTokenIssuer accessTokenIssuer;
    @Autowired private JdbcTemplate jdbc;

    @ParameterizedTest
    @ValueSource(strings = {"IOS", "ANDROID"})
    @DisplayName("등록하기 전에도 로그인 없이 200이고 세 값이 모두 있으며 null이다")
    void getAppVersion_notRegistered_returnsNulls(String platform) throws Exception {
        assertCurrent(platform, NOT_REGISTERED);
    }

    @Test
    @DisplayName("등록하면 저장된 값을 돌려주고 다음 조회에 바로 나오며, 다른 플랫폼은 그대로다")
    void register_first_isReadImmediately(CapturedOutput output) throws Exception {
        String saved = version("1.9.0", "1.10.0");

        register("IOS", saved)
                .andExpect(status().isOk())
                .andExpect(content().json(saved, JsonCompareMode.STRICT));

        assertCurrent("IOS", saved);
        assertCurrent("ANDROID", NOT_REGISTERED);
        assertThat(output.getAll()).doesNotContain(ADMIN_TOKEN);
    }

    @Test
    @DisplayName("다시 등록하면 그 플랫폼의 값만 바뀌고 행과 만든 시각은 그대로다")
    void register_again_changesOnlyThatPlatform() throws Exception {
        String android = version("3.0.0", "3.0.0");
        register("IOS", version("1.0.0", "2.0.0")).andExpect(status().isOk());
        register("ANDROID", android).andExpect(status().isOk());
        jdbc.update(
                "update app_versions set created_at = '2020-01-01Z', updated_at = '2020-01-01Z'");

        String changed =
                """
                {"minimumVersion": "0.9.0", "latestVersion": "1.5.0",
                 "storeUrl": "https://store.example.com/other"}""";
        register("IOS", changed).andExpect(status().isOk());

        assertCurrent("IOS", changed);
        assertCurrent("ANDROID", android);
        assertThat(
                        jdbc.queryForList(
                                "select platform from app_versions"
                                        + " where created_at = '2020-01-01Z'"
                                        + " and updated_at > now() - interval '1 minute'",
                                String.class))
                .containsExactly("IOS");
        assertThat(count()).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Bearer wrong", "Bearer", "Basic abc", "wrong"})
    @DisplayName("잘못된 Authorization 헤더를 함께 보내도 조회한다")
    void getAppVersion_invalidAuthorization_isIgnored(String authorization) throws Exception {
        mockMvc.perform(get(PUBLIC_PATH, "IOS").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("공개 경로는 GET만 열려 있다")
    void publicPath_otherMethods_returnA001() throws Exception {
        mockMvc.perform(put(PUBLIC_PATH, "IOS")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete(PUBLIC_PATH, "IOS")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/app-versions")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/app-versions/IOS/other")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"WEB", "ios", "Android", "0", "null"})
    @DisplayName("모르는 플랫폼은 조회도 등록도 C001이다")
    void unknownPlatform_returnsC001(String platform) throws Exception {
        assertC001(mockMvc.perform(get(PUBLIC_PATH, platform)));
        assertC001(register(platform, version("1.0.0", "1.0.0")));

        assertThat(count()).isZero();
    }

    @ParameterizedTest
    @CsvSource({
        "1.9.0, 1.10.0",
        "1.10.0, 1.10.0",
        "0.0.0, 0.0.1",
        "999999999.999999999.999999999, 999999999.999999999.999999999"
    })
    @DisplayName("최소 버전이 최신 버전과 같거나 숫자로 더 낮으면 받는다")
    void register_validVersions_areAccepted(String minimum, String latest) throws Exception {
        register("IOS", version(minimum, latest)).andExpect(status().isOk());

        assertCurrent("IOS", version(minimum, latest));
    }

    @ParameterizedTest
    @CsvSource({"1.10.0, 1.9.0", "2.0.0, 1.99.99", "1.0.1, 1.0.0", "10.0.0, 9.0.0"})
    @DisplayName("최소 버전이 최신 버전보다 높으면 C001이고 저장된 값이 그대로다")
    void register_minimumAboveLatest_changesNothing(String minimum, String latest)
            throws Exception {
        assertRejectedWithoutChange(version(minimum, latest))
                .andExpect(
                        jsonPath("$.fieldErrors[*].reason").value(hasItem("최소 버전이 최신 버전보다 높습니다")));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "null",
                "\"\"",
                "\"1\"",
                "\"1.2\"",
                "\"1.2.3.4\"",
                "\"1.2.\"",
                "\"1..3\"",
                "\"v1.2.3\"",
                "\"1.2.3-beta\"",
                "\"1.2.x\"",
                "\"-1.2.3\"",
                "\"+1.2.3\"",
                "\"1,2,3\"",
                // 앞자리 0
                "\"01.2.3\"",
                "\"1.02.3\"",
                "\"1.2.00\"",
                // 숫자 하나는 9자리까지
                "\"1000000000.0.0\"",
                "\"0.0.99999999999999999999\"",
                // 공백과 줄바꿈
                "\" 1.2.3\"",
                "\"1.2.3 \"",
                "\"1. 2.3\"",
                "\"1.2.3\\n\"",
                "\"\\n1.2.3\"",
                "\"1.2.3\\r\\n\"",
                "\"1.2.3\\u0000\"",
                // 전각 숫자와 점, 다른 문자의 숫자
                "\"１.2.3\"",
                "\"1．2．3\"",
                "\"1.٢.3\"",
                "1.2",
                "[]",
                "{}"
            })
    @DisplayName("버전이 빠졌거나 숫자.숫자.숫자가 아니면 C001이고 저장된 값이 그대로다")
    void register_invalidVersion_changesNothing(String value) throws Exception {
        assertRejectedWithoutChange(json(value, "\"2.0.0\"", "\"" + STORE_URL + "\""));
        assertRejectedWithoutChange(json("\"1.0.0\"", value, "\"" + STORE_URL + "\""));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://store.example.com",
                "https://store.example.com/",
                "https://store.example.com/kr/app/%EC%95%B1/id1?mt=8&l=ko#top",
                "https://store.example.com?id=com.example.app"
            })
    @DisplayName("https 주소를 받는다")
    void register_httpsUrl_isAccepted(String url) throws Exception {
        register("IOS", json("\"1.0.0\"", "\"1.0.0\"", "\"" + url + "\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.storeUrl").value(url));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "null",
                "\"\"",
                "\" \"",
                "\"http://store.example.com/app\"",
                "\"HTTP://store.example.com/app\"",
                "\"market://details?id=1\"",
                "\"javascript:alert(1)\"",
                "\"//store.example.com/app\"",
                "\"store.example.com/app\"",
                "\"https:store.example.com\"",
                "\"https://\"",
                "\"https:///app\"",
                "\"https://app\"",
                "\"https://user@store.example.com/app\"",
                "\" https://store.example.com/app\"",
                "\"https://store.example.com/app \"",
                "\"https://store.example.com/app\\n\"",
                "\"https://store.example.com/a b\"",
                "\"https://store.example.com/앱\"",
                "\"https://store.example.com/\\u0000\"",
                "1",
                "[]"
            })
    @DisplayName("주소가 빠졌거나 https 주소가 아니면 C001이고 저장된 값이 그대로다")
    void register_invalidUrl_changesNothing(String value) throws Exception {
        assertRejectedWithoutChange(json("\"1.0.0\"", "\"2.0.0\"", value));
    }

    @Test
    @DisplayName("주소는 500자까지 받는다")
    void register_urlLength_isLimited() throws Exception {
        String url = "https://store.example.com/";
        String longest = url + "a".repeat(500 - url.length());

        assertRejectedWithoutChange(json("\"1.0.0\"", "\"2.0.0\"", "\"" + longest + "a\""));
        register("IOS", json("\"1.0.0\"", "\"2.0.0\"", "\"" + longest + "\""))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {".a", "/a", "."})
    @DisplayName("주소가 아주 길어도 500이 아니라 C001이다")
    void register_hugeUrl_changesNothing(String part) throws Exception {
        assertRejectedWithoutChange(
                json(
                        "\"1.0.0\"",
                        "\"2.0.0\"",
                        "\"https://store.example.com" + part.repeat(100_000) + "\""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "[]", "null", "{\"minimumVersion\": "})
    @DisplayName("본문이 비었거나 형식이 틀리면 C001이고 저장된 값이 그대로다")
    void register_invalidBody_changesNothing(String request) throws Exception {
        assertRejectedWithoutChange(request);
    }

    @Test
    @DisplayName("틀린 값이 어느 항목인지 알려 준다")
    void register_invalidValue_reportsField() throws Exception {
        register("IOS", json("\"1.2\"", "\"2.0.0\"", "\"" + STORE_URL + "\""))
                .andExpect(jsonPath("$.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("minimumVersion"));
    }

    @Test
    @DisplayName("ADMIN_TOKEN이 없거나 틀리거나, 작업 토큰이나 Access Token이면 401(A001)이고 저장하지 않는다")
    void register_withoutAdminToken_returnsA001() throws Exception {
        assertA001(null, null);
        assertA001("X-Admin-Token", "wrong");
        assertA001("X-Admin-Token", JOB_TOKEN);
        assertA001("X-Job-Token", JOB_TOKEN);
        assertA001(HttpHeaders.AUTHORIZATION, "Bearer " + accessTokenIssuer.issue(1L).value());

        assertThat(count()).isZero();
    }

    @RepeatedTest(20)
    @DisplayName("같은 플랫폼을 동시에 처음 등록해도 모두 성공하고 한 요청의 값만 온전히 남는다")
    void register_firstTimeConcurrently_savesOnce() throws Exception {
        String first = version("1.0.0", "1.0.1");
        String second = version("2.0.0", "2.0.1");

        List<Object> statuses =
                Concurrently.run(
                        statusOf(first),
                        statusOf(second),
                        statusOf(first),
                        statusOf(second),
                        statusOf(first),
                        statusOf(second));

        assertThat(statuses).containsOnly(200);
        assertThat(
                        jdbc.queryForList(
                                "select minimum_version || ' ' || latest_version from app_versions",
                                String.class))
                .singleElement()
                .isIn("1.0.0 1.0.1", "2.0.0 2.0.1");
    }

    @Test
    @DisplayName("요청을 거치지 않아도 모르는 플랫폼은 DB에 저장되지 않는다")
    void insert_unknownPlatform_isRejected() {
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "insert into app_versions (platform, minimum_version,"
                                                + " latest_version, store_url, created_at,"
                                                + " updated_at) values ('WEB', '1.0.0', '1.0.0',"
                                                + " 'https://a.example', now(), now())"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("조회 API만 공개 API로 문서에 나오고, 앱이 비교하는 방법과 null일 수 있는 값이 적혀 있다")
    void docs_describePublicApiOnly() throws Exception {
        String operation = "$.paths['/api/v1/app-versions/{platform}'].get";
        String properties = "$.components.schemas.AppVersionResponse.properties";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(operation + ".security").isEmpty())
                .andExpect(jsonPath(operation + ".responses").value(not(hasKey("401"))))
                .andExpect(jsonPath(operation + ".responses").value(hasKey("400")))
                .andExpect(
                        jsonPath(operation + ".parameters[0].schema.enum")
                                .value(containsInAnyOrder("IOS", "ANDROID")))
                .andExpect(
                        jsonPath(operation + ".description")
                                .value(
                                        allOf(
                                                containsString("minimumVersion보다 낮으면"),
                                                containsString("latestVersion보다 낮으면"),
                                                containsString("숫자로 비교"),
                                                containsString("조회에 실패"))))
                .andExpect(
                        jsonPath(properties + ".minimumVersion.type")
                                .value(containsInAnyOrder("string", "null")))
                .andExpect(
                        jsonPath(properties + ".latestVersion.type")
                                .value(containsInAnyOrder("string", "null")))
                .andExpect(
                        jsonPath(properties + ".storeUrl.type")
                                .value(containsInAnyOrder("string", "null")))
                .andExpect(content().string(not(containsString("internal/"))))
                .andExpect(content().string(not(containsStringIgnoringCase("admin"))));
    }

    private void assertCurrent(String platform, String expected) throws Exception {
        mockMvc.perform(get(PUBLIC_PATH, platform))
                .andExpect(status().isOk())
                .andExpect(content().json(expected, JsonCompareMode.STRICT));
    }

    private ResultActions assertRejectedWithoutChange(String request) throws Exception {
        register("IOS", version("1.0.0", "1.1.0")).andExpect(status().isOk());
        List<Map<String, Object>> before = jdbc.queryForList("select * from app_versions");

        ResultActions response = register("IOS", request);

        assertC001(response);
        assertThat(jdbc.queryForList("select * from app_versions")).isEqualTo(before);
        return response;
    }

    private static void assertC001(ResultActions response) throws Exception {
        response.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("C001"));
    }

    private void assertA001(String header, String value) throws Exception {
        var request =
                put(ADMIN_PATH, "IOS")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(version("1.0.0", "1.0.0"));
        if (header != null) {
            request.header(header, value);
        }
        mockMvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"));
    }

    private Callable<Object> statusOf(String body) {
        return () -> register("IOS", body).andReturn().getResponse().getStatus();
    }

    private ResultActions register(String platform, String body) throws Exception {
        return mockMvc.perform(
                put(ADMIN_PATH, platform)
                        .header("X-Admin-Token", ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private static String version(String minimum, String latest) {
        return json("\"" + minimum + "\"", "\"" + latest + "\"", "\"" + STORE_URL + "\"");
    }

    /** 각 값은 JSON 그대로다. */
    private static String json(String minimum, String latest, String storeUrl) {
        return "{\"minimumVersion\": "
                + minimum
                + ", \"latestVersion\": "
                + latest
                + ", \"storeUrl\": "
                + storeUrl
                + "}";
    }

    private Integer count() {
        return jdbc.queryForObject("select count(*) from app_versions", Integer.class);
    }
}
