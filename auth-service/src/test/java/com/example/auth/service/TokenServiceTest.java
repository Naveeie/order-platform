package com.example.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.auth.config.JwtConfig;
import com.example.auth.config.JwtProperties;
import com.example.auth.model.User;
import com.nimbusds.jose.jwk.JWKSet;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

class TokenServiceTest {

    @Test
    void issuedTokenVerifiesAgainstPublishedKey() throws Exception {
        JwtProperties props = new JwtProperties(
                "http://localhost:8081", Duration.ofMinutes(15), "test-key", null, null);
        JWKSet jwkSet = new JwtConfig().jwkSet(props);
        JwtEncoder encoder = new JwtConfig().jwtEncoder(jwkSet);
        TokenService tokens = new TokenService(encoder, props);

        String token = tokens.issue(new User("user@example.com", "unused", "USER"));

        RSAPublicKey publicKey = (RSAPublicKey) jwkSet.toPublicJWKSet().getKeys().get(0).toRSAKey().toPublicKey();
        Jwt jwt = NimbusJwtDecoder.withPublicKey(publicKey).build().decode(token);

        assertThat(jwt.getClaimAsString("role")).isEqualTo("USER");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("http://localhost:8081");
        assertThat(jwt.getSubject()).isNotBlank();
    }
}
