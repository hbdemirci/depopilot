package com.depopilot.server.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.RSAKey;
import java.security.KeyPairGenerator;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class JwtKeysTest {

    @Test
    void parsesPemAndSingleLineBase64() throws Exception {
        RSAKey generated = JwtKeys.generate();
        byte[] der = generated.toRSAPrivateKey().getEncoded();
        String base64 = Base64.getEncoder().encodeToString(der);
        String pem = "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder().encodeToString(der)
                + "\n-----END PRIVATE KEY-----\n";

        RSAKey fromBase64 = JwtKeys.parse(base64);
        RSAKey fromPem = JwtKeys.parse(pem);
        RSAKey fromEscapedPem = JwtKeys.parse(pem.replace("\n", "\\n"));

        assertThat(fromBase64.getKeyID()).isEqualTo(generated.getKeyID());
        assertThat(fromPem.toPublicJWK()).isEqualTo(generated.toPublicJWK());
        assertThat(fromEscapedPem.toPublicJWK()).isEqualTo(generated.toPublicJWK());
        assertThat(fromPem.isPrivate()).isTrue();
    }

    @Test
    void invalidKeyMessageDoesNotEchoTheInput() {
        assertThatThrownBy(() -> JwtKeys.parse("gizli-olmayan-ama-gecersiz"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("JWT_PRIVATE_KEY okunamadı")
                .hasMessageNotContaining("gizli-olmayan");
    }

    @Test
    void rejectsShortKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(1024);
        String weak = Base64.getEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded());
        assertThatThrownBy(() -> JwtKeys.parse(weak)).hasMessage("JWT_PRIVATE_KEY en az 2048 bit olmalı.");
    }

    @Test
    void propertiesNeverPrintTheKey() {
        assertThat(new JwtProperties(null, null, "MIIEv-gizli").toString()).doesNotContain("MIIEv");
    }
}
