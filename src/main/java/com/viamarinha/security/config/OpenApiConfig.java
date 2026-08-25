package com.viamarinha.security.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Métadonnées et schéma de sécurité du contrat OpenAPI.
 *
 * Construit par un bean plutôt que par les annotations @OpenAPIDefinition / @SecurityScheme,
 * pour une raison précise : l'URL de découverte OIDC doit être *dérivée* de l'issuer-uri du
 * resource server, et une annotation ne peut porter qu'une constante. La coder en dur créerait
 * une seconde source de vérité pour la même URL — or CLAUDE.md prévoit déjà qu'elle changera
 * à la dockerisation (localhost:8081 -> nom de service). Le bouton Authorize de Swagger UI
 * pointerait alors silencieusement sur un Keycloak qui n'existe plus.
 *
 * C'est le même raisonnement que la méthode issuerUri() unique de KeycloakRealmRolesIT : dès
 * qu'une valeur est construite à deux endroits, elle finit par diverger.
 *
 * ⚠️ Le bloc `servers` est en revanche figé en dur, et ce n'est pas une incohérence. Sans lui
 * springdoc dérive l'URL du serveur de la requête entrante — « http://localhost » sous MockMvc,
 * « http://localhost:8080 » sur l'application réelle. Le spec dépendrait du contexte
 * d'exécution et OpenApiContractIT échouerait au hasard, sur une différence qui ne traduit
 * aucun changement de contrat.
 */
@Configuration
public class OpenApiConfig {

    public static final String SECURITY_SCHEME_NAME = "keycloak";

    /**
     * Découplé de spring.security.oauth2.resourceserver.jwt.issuer-uri par une propriété
     * dédiée, qui s'y réfère par défaut (voir application.yml). L'indirection sert aux tests :
     * OpenApiContractIT tourne contre un faux endpoint OIDC sur port aléatoire, et sans elle
     * le spec généré changerait à chaque exécution.
     */
    @Value("${app.openapi.oidc-issuer-uri}")
    private String oidcIssuerUri;

    @Bean
    public OpenAPI demoBankOpenAPI() {

        // Type OPENIDCONNECT et non OAUTH2 : les URL d'autorisation et de token viennent
        // alors de la découverte, au lieu d'être recopiées ici une par une.
        SecurityScheme keycloak = new SecurityScheme()
                .type(SecurityScheme.Type.OPENIDCONNECT)
                .description("""
                        Authorization Code + PKCE contre le realm demo-bank.
                        Le client swagger-ui est public : aucun secret n'est demandé.
                        """)
                .openIdConnectUrl(oidcIssuerUri + "/.well-known/openid-configuration");

        return new OpenAPI()
                .info(new Info()
                        .title("API demo-bank")
                        // Version du contrat, volontairement distincte de celle de l'artefact
                        // Maven : le pom bouge à chaque build, le contrat non.
                        .version("v1")
                        .description("""
                                API de gestion de livres protégée par Keycloak (OAuth2 / OIDC).

                                Les droits sont portés par SecurityConfig : lecture et création \
                                exigent le rôle USER, modification et suppression le rôle ADMIN. \
                                ADMIN est un rôle composite qui inclut USER, donc un administrateur \
                                passe aussi les règles USER.

                                Les erreurs suivent la RFC 7807 (application/problem+json).
                                """))
                .servers(List.of(new Server()
                        .url("http://localhost:8080")
                        .description("Développement local")))
                .components(new Components().addSecuritySchemes(SECURITY_SCHEME_NAME, keycloak))
                // Exigence globale : tous les endpoints la portent, sauf ceux qui la retirent
                // explicitement via @SecurityRequirements (cf. /public/ping).
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME));
    }
}
