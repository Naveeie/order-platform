package com.example.auth.controller;

import com.nimbusds.jose.jwk.JWKSet;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Publishes the PUBLIC key set. Resource servers fetch this to verify signatures. */
@RestController
public class JwksController {

    private final JWKSet publicKeys;

    public JwksController(JWKSet jwkSet) {
        this.publicKeys = jwkSet.toPublicJWKSet();
    }

    @GetMapping("/.well-known/jwks.json")
    public Map<String, Object> jwks() {
        return publicKeys.toJSONObject();
    }
}
