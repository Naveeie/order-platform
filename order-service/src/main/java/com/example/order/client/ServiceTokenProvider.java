package com.example.order.client;

import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.ClientHttpRequestFactories;
import org.springframework.boot.web.client.ClientHttpRequestFactorySettings;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Gives background work a token for calling inventory when no user is logged in. It logs in as the
 * service account and reuses the token until shortly before it expires.
 */
@Component
public class ServiceTokenProvider {

    private static final Duration REFRESH_MARGIN = Duration.ofMinutes(1);

    private final RestClient restClient;
    private final String email;
    private final String password;
    private String token;
    private Instant expiresAt = Instant.EPOCH;

    public ServiceTokenProvider(RestClient.Builder builder,
                                @Value("${app.auth.base-url}") String authBaseUrl,
                                @Value("${app.service-account.email}") String email,
                                @Value("${app.service-account.password}") String password) {
        this.restClient = builder.baseUrl(authBaseUrl)
                .requestFactory(ClientHttpRequestFactories.get(ClientHttpRequestFactorySettings.DEFAULTS
                        .withConnectTimeout(Duration.ofSeconds(2))
                        .withReadTimeout(Duration.ofSeconds(3))))
                .build();
        this.email = email;
        this.password = password;
    }

    /** Returns a valid service token, logging in again when the cached one is near expiry. */
    public synchronized String get() {
        if (token == null || Instant.now().isAfter(expiresAt.minus(REFRESH_MARGIN))) {
            TokenResponse response = restClient.post()
                    .uri("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new LoginRequest(email, password))
                    .retrieve()
                    .body(TokenResponse.class);
            token = response.accessToken();
            expiresAt = Instant.now().plusSeconds(response.expiresIn());
        }
        return token;
    }

    record LoginRequest(String email, String password) {}

    record TokenResponse(String accessToken, String tokenType, long expiresIn) {}
}
