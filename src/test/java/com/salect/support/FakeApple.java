package com.salect.support;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 테스트에서 만든 키로 ID 토큰을 발급하고, 공개 키 조회와 인가 코드 교환, 토큰 폐기 요청을 받는 가짜 애플. */
public class FakeApple implements AutoCloseable {

    public static final String ISSUER = "https://appleid.apple.com";
    public static final String BUNDLE_ID = "com.salect.test";
    public static final String TEAM_ID = "TESTTEAM01";
    public static final String KEY_ID = "TESTKEY001";
    public static final String AUTHORIZATION_CODE = "c0a1b2c3.0.test-authorization-code";
    public static final String REFRESH_TOKEN = "r0a1b2c3.0.test-refresh-token";
    public static final String ACCESS_TOKEN = "a0a1b2c3.0.test-access-token";

    private static final KeyPair CLIENT_KEY = newEcKey("secp256r1");

    private final RSAKey key = FakeKakao.newKey("apple-key");
    private final HttpServer server;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private volatile int keysStatus = 200;
    private volatile HttpHandler tokenHandler = respond(500, "{}");
    private volatile HttpHandler revokeHandler = respond(200, "");

    /** 받은 토큰 교환·폐기 요청. */
    public record Request(
            String method, String path, String contentType, Map<String, String> form) {}

    public FakeApple() {
        try {
            server =
                    HttpServer.create(
                            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        handle(
                "/auth/keys",
                exchange ->
                        respond(keysStatus, new JWKSet(key.toPublicJWK()).toString())
                                .handle(exchange));
        handle("/auth/token", recording(exchange -> tokenHandler.handle(exchange)));
        handle("/auth/revoke", recording(exchange -> revokeHandler.handle(exchange)));
        server.setExecutor(executor);
        server.start();
    }

    private void handle(String path, HttpHandler handler) {
        server.createContext(
                path,
                exchange -> {
                    handler.handle(exchange);
                    exchange.close();
                });
    }

    private HttpHandler recording(HttpHandler handler) {
        return exchange -> {
            String body =
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(
                    new Request(
                            exchange.getRequestMethod(),
                            exchange.getRequestURI().toString(),
                            exchange.getRequestHeaders().getFirst("Content-Type"),
                            parseForm(body)));
            handler.handle(exchange);
        };
    }

    public static HttpHandler respond(int status, String json) {
        return exchange -> {
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json;charset=UTF-8");
            exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
            exchange.getResponseBody().write(body);
        };
    }

    /** 인가 코드 교환에 성공해 이 사용자의 토큰을 준다. */
    public HttpHandler issueTokensFor(String userId) {
        return respond(
                200,
                """
                {"access_token": "%s", "token_type": "Bearer", "expires_in": 3600,
                 "refresh_token": "%s", "id_token": "%s"}
                """
                        .formatted(ACCESS_TOKEN, REFRESH_TOKEN, idToken(userId, "nonce")));
    }

    public void onToken(HttpHandler handler) {
        tokenHandler = handler;
    }

    public void onRevoke(HttpHandler handler) {
        revokeHandler = handler;
    }

    public void respondKeysWith(int status) {
        keysStatus = status;
    }

    public List<Request> requests() {
        return List.copyOf(requests);
    }

    public List<String> requestedPaths() {
        return requests.stream().map(Request::path).toList();
    }

    public void clearRequests() {
        requests.clear();
    }

    public URI uri(String path) {
        return URI.create("http://localhost:" + server.getAddress().getPort() + path);
    }

    public URL jwkSetUri() {
        try {
            return uri("/auth/keys").toURL();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public RSAKey key() {
        return key;
    }

    /** 우리 앱에 정상 발급된 토큰의 내용. 테스트가 필요한 항목만 바꿔 쓴다. */
    public static JWTClaimsSet.Builder claims(String userId, String nonce) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(BUNDLE_ID)
                .subject(userId)
                .claim("nonce", nonce)
                .claim("nonce_supported", true)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(3600)));
    }

    public String idToken(String userId, String nonce) {
        return sign(claims(userId, nonce).build());
    }

    public String sign(JWTClaimsSet claims) {
        return FakeKakao.sign(claims, key);
    }

    /** client_secret 서명 키(.p8 파일 내용). */
    public static String privateKeyPem() {
        return pem(CLIENT_KEY);
    }

    public static ECPublicKey clientPublicKey() {
        return (ECPublicKey) CLIENT_KEY.getPublic();
    }

    public static String pem(KeyPair keyPair) {
        return "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, new byte[] {'\n'})
                        .encodeToString(keyPair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----";
    }

    public static KeyPair newEcKey(String curve) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec(curve));
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, String> parseForm(String body) {
        Map<String, String> form = new LinkedHashMap<>();
        for (String pair : body.split("&")) {
            String[] parts = pair.split("=", 2);
            form.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
        }
        return form;
    }

    @Override
    public void close() {
        // 일부러 응답을 늦추고 있는 핸들러를 깨워 바로 끝낸다
        executor.shutdownNow();
        server.stop(0);
    }
}
