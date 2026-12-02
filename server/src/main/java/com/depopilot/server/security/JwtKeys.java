package com.depopilot.server.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;

/** JWT imza anahtarı: yapılandırmadan okunur ya da geçici olarak üretilir. Anahtar içeriği hiçbir mesaja yazılmaz. */
final class JwtKeys {

    static final int MIN_KEY_BITS = 2048;

    private JwtKeys() {
    }

    /** PKCS#8 RSA özel anahtarı: PEM ({@code -----BEGIN PRIVATE KEY-----}) ya da tek satır base64 DER. */
    static RSAKey parse(String encoded) {
        String base64 = encoded
                .replaceAll("-----(BEGIN|END) PRIVATE KEY-----", "")
                .replace("\\n", "")
                .replaceAll("\\s", "");
        RSAPrivateCrtKey privateKey;
        RSAPublicKey publicKey;
        try {
            KeyFactory factory = KeyFactory.getInstance("RSA");
            if (!(factory.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)))
                    instanceof RSAPrivateCrtKey crt)) {
                throw new IllegalStateException("JWT_PRIVATE_KEY bir RSA (CRT) özel anahtarı değil.");
            }
            privateKey = crt;
            publicKey = (RSAPublicKey) factory.generatePublic(
                    new RSAPublicKeySpec(crt.getModulus(), crt.getPublicExponent()));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException(
                    "JWT_PRIVATE_KEY okunamadı: PKCS#8 biçiminde RSA özel anahtarı (PEM ya da base64) bekleniyor.");
        }
        if (publicKey.getModulus().bitLength() < MIN_KEY_BITS) {
            throw new IllegalStateException("JWT_PRIVATE_KEY en az " + MIN_KEY_BITS + " bit olmalı.");
        }
        return build(publicKey, privateKey);
    }

    static RSAKey generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(MIN_KEY_BITS);
            var pair = generator.generateKeyPair();
            return build((RSAPublicKey) pair.getPublic(), (RSAPrivateCrtKey) pair.getPrivate());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("JWT anahtarı üretilemedi", e);
        }
    }

    private static RSAKey build(RSAPublicKey publicKey, RSAPrivateCrtKey privateKey) {
        try {
            return new RSAKey.Builder(publicKey)
                    .privateKey(privateKey)
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256)
                    .keyIDFromThumbprint()
                    .build();
        } catch (JOSEException e) {
            throw new IllegalStateException("JWT anahtar kimliği hesaplanamadı", e);
        }
    }
}
