package com.example.auth.config;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Key paths are optional: when both are null, an ephemeral RSA key pair is generated at startup.
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        String issuer,
        Duration ttl,
        String keyId,
        Path privateKeyPath,
        Path publicKeyPath) {}
