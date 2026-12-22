package com.salect.support;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;

/** 테스트에서 만든 RSA 키로 ID 토큰을 발급하고, 그 공개 키를 로컬 JWKS로 내주는 가짜 카카오. */
public class FakeKakao implements AutoCloseable {

    public static final String ISSUER = "https://kauth.kakao.com";
    public static final String APP_KEY = "test-native-app-key";

    private volatile RSAKey key = newKey("kakao-key");
    private final HttpServer server;
    private final AtomicInteger requestCount = new AtomicInteger();
    private volatile int status = 200;
    private volatile long delayMillis;

    public FakeKakao() {
        try {
            server =
                    HttpServer.create(
                            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext(
                "/jwks.json",
                exchange -> {
                    requestCount.incrementAndGet();
                    sleep(delayMillis);
                    byte[] body =
                            new JWKSet(key.toPublicJWK())
                                    .toString()
                                    .getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(status, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        server.start();
    }

    public URL jwkSetUri() {
        try {
            return URI.create("http://localhost:" + server.getAddress().getPort() + "/jwks.json")
                    .toURL();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public void respondWith(int status) {
        this.status = status;
    }

    public void delayResponse(long millis) {
        this.delayMillis = millis;
    }

    /** 새 key id의 키로 바꾼다. 이전 키는 공개 키 목록에서 빠진다. */
    public void rotateKey() {
        key = newKey("rotated-key");
    }

    public int requestCount() {
        return requestCount.get();
    }

    public RSAKey key() {
        return key;
    }

    /** 우리 앱에 정상 발급된 토큰의 내용. 테스트가 필요한 항목만 바꿔 쓴다. */
    public static JWTClaimsSet.Builder claims(String userId, String nonce) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(APP_KEY)
                .subject(userId)
                .claim("nonce", nonce)
                .claim("auth_time", now.getEpochSecond())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(3600)));
    }

    public String idToken(String userId, String nonce) {
        return sign(claims(userId, nonce).build(), key);
    }

    public String sign(JWTClaimsSet claims) {
        return sign(claims, key);
    }

    public static String sign(JWTClaimsSet claims, RSAKey signingKey) {
        try {
            SignedJWT jwt =
                    new SignedJWT(
                            new JWSHeader.Builder(JWSAlgorithm.RS256)
                                    .keyID(signingKey.getKeyID())
                                    .build(),
                            claims);
            jwt.sign(new RSASSASigner(signingKey));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    public static RSAKey newKey(String keyId) {
        try {
            return new RSAKeyGenerator(2048).keyID(keyId).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
