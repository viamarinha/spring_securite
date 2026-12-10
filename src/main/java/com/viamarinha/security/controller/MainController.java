package com.viamarinha.security.controller;

import com.viamarinha.security.dto.ProfileResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.viamarinha.security.config.OpenApiConfig.UNAUTHORIZED;

@Slf4j
@RestController
public class MainController {

    // Retire l'exigence de sécurité globale déclarée par OpenApiConfig : sans cette
    // annotation vide, le spec présenterait /public/ping comme protégé, alors que
    // SecurityConfig le laisse justement en permitAll.
    @SecurityRequirements
    @GetMapping("/public/ping")
    public String publicPing() {
        return "Public OK";
    }

    // Authentifié sans rôle requis : jamais de 403, seulement 401.
    @ApiResponse(responseCode = "200", description = "Les claims du token")
    @ApiResponse(responseCode = "401", ref = UNAUTHORIZED)
    @GetMapping("/api/profile")
    public ProfileResponse profile(Authentication authentication) {

        log.info("Appel à /api/profile");
        Jwt jwt = (Jwt) authentication.getPrincipal();

        log.debug("Utilisateur authentifié: {}", jwt.getClaimAsString("preferred_username"));
        log.debug("Subject JWT: {}", jwt.getSubject());

        // getClaimAsString renvoie null pour un claim absent, et le record l'accepte.
        // L'ancien Map.of levait une NullPointerException dans ce cas : un token sans
        // email ni scope produisait un 500 au lieu d'une réponse partielle.
        return new ProfileResponse(
                jwt.getSubject(),
                jwt.getIssuer() != null ? jwt.getIssuer().toString() : null,
                jwt.getClaimAsString("preferred_username"),
                jwt.getClaimAsString("email"),
                jwt.getClaimAsString("scope")
        );
    }

    @ApiResponse(responseCode = "200", description = "Salutation nominative")
    @ApiResponse(responseCode = "401", ref = UNAUTHORIZED)
    @GetMapping("/api/hello")
    public String hello(Authentication authentication) {

        Jwt jwt = (Jwt) authentication.getPrincipal();
        String name = jwt.getClaimAsString("preferred_username");

        log.info("Hello response for user: {}", name);
        return "Bonjour " + name;
    }
}
