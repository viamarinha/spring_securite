package com.viamarinha.security.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Slf4j
@RestController
public class MainController {

    @GetMapping("/public/ping")
    public String publicPing() {
        return "Public OK";
    }

    @GetMapping("/api/profile")
    public Map<String, Object> profile(Authentication authentication) {

        log.info("Appel à /api/profile");
        Jwt jwt = (Jwt) authentication.getPrincipal();

        log.debug("Utilisateur authentifié: {}", jwt.getClaimAsString("preferred_username"));
        log.debug("Subject JWT: {}", jwt.getSubject());
        return Map.of(
                "subject", jwt.getSubject(),
                "issuer", jwt.getIssuer().toString(),
                "username", jwt.getClaimAsString("preferred_username"),
                "email", jwt.getClaimAsString("email"),
                "scope", jwt.getClaimAsString("scope")
        );
    }

    @GetMapping("/api/hello")
    public String hello(Authentication authentication) {

        Jwt jwt = (Jwt) authentication.getPrincipal();
        String name = jwt.getClaimAsString("preferred_username");

        log.info("Hello response for user: {}", name);
        return "Bonjour " + name;
    }
}