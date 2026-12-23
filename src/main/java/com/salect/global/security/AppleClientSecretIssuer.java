package com.salect.global.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

/** 애플 토큰 API에 우리 앱을 증명하는 client_secret(ES256 JWT)을 만든다. */
class AppleClientSecretIssuer {

    private static final Duration TTL = Duration.ofMinutes(5);
    private static final String PEM_HEADER = "-----BEGIN PRIVATE KEY-----";
    private static final String PEM_FOOTER = "-----END PRIVATE KEY-----";

    private final AppleProperties properties;
    private final AppleRevokeProperties revokeProperties;
    private final JWSSigner signer;
    private final Clock clock;

    /** 개인 키 형식이 틀리면 IllegalStateException을 던진다. */
    AppleClientSecretIssuer(
            AppleProperties properties, AppleRevokeProperties revokeProperties, Clock clock) {
        this.properties = properties;
        this.revokeProperties = revokeProperties;
        this.signer = signer(revokeProperties.privateKey());
        this.clock = clock;
    }

    String issue() throws JOSEException {
        Instant now = clock.instant();
        SignedJWT jwt =
                new SignedJWT(
                        new JWSHeader.Builder(JWSAlgorithm.ES256)
                                .keyID(revokeProperties.keyId())
                                .build(),
                        new JWTClaimsSet.Builder()
                                .issuer(revokeProperties.teamId())
                                .subject(properties.bundleId())
                                .audience(properties.issuer())
                                .issueTime(Date.from(now))
                                .expirationTime(Date.from(now.plus(TTL)))
                                .build());
        jwt.sign(signer);
        return jwt.serialize();
    }

    private static JWSSigner signer(String pem) {
        try {
            JWSSigner signer = new ECDSASigner(parse(pem));
            if (signer.supportedJWSAlgorithms().contains(JWSAlgorithm.ES256)) {
                return signer;
            }
        } catch (GeneralSecurityException | JOSEException | RuntimeException e) {
            // 원인 예외의 메시지에 키 내용이 섞일 수 있어 연결하지 않고 아래에서 새로 던진다
        }
        throw new IllegalStateException(
                "애플 개인 키(APPLE_PRIVATE_KEY)는 .p8 파일 내용(PEM, P-256) 그대로여야 합니다.");
    }

    private static ECPrivateKey parse(String pem) throws GeneralSecurityException {
        if (!pem.startsWith(PEM_HEADER) || !pem.endsWith(PEM_FOOTER)) {
            throw new IllegalArgumentException();
        }
        String base64 =
                pem.substring(PEM_HEADER.length(), pem.length() - PEM_FOOTER.length())
                        .replaceAll("\\s", "");
        byte[] encoded = Base64.getDecoder().decode(base64);
        return (ECPrivateKey)
                KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(encoded));
    }
}
