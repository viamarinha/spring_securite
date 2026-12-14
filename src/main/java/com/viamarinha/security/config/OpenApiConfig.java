package com.viamarinha.security.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.Scopes;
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
 * pour une raison précise : les URL d'autorisation et de token doivent être *dérivées* de
 * l'issuer-uri du resource server, et une annotation ne peut porter qu'une constante. La coder en dur créerait
 * une seconde source de vérité pour la même URL — or CLAUDE.md prévoit déjà qu'elle changera
 * à la dockerisation (localhost:8081 -> nom de service). Le bouton Authorize de Swagger UI
 * pointerait alors silencieusement sur un Keycloak qui n'existe plus.
 *
 * C'est le même raisonnement que la méthode issuerUri() unique de KeycloakRealmRolesIT : dès
 * qu'une valeur est construite à deux endroits, elle finit par diverger.
 *
 * ⚠️ Le bloc `servers` est en revanche FIXÉ par configuration, et jamais laissé à springdoc.
 * Sans lui, springdoc dérive l'URL du serveur de la requête entrante — « http://localhost »
 * sous MockMvc, « http://localhost:8080 » sur l'application réelle. Le spec dépendrait du
 * contexte d'exécution et OpenApiContractIT échouerait au hasard, sur une différence qui ne
 * traduit aucun changement de contrat.
 * Fixé ne veut pas dire figé en dur : la valeur vient de app.openapi.server-url, qui vaut
 * http://localhost:8080 par défaut (application.yml) — donc le spec du contrat ne bouge pas —
 * et que la démo AWS surcharge par l'environnement. Figée en dur, l'URL faisait appeler au
 * bouton Execute de Swagger UI le poste du visiteur au lieu du serveur.
 */
@Configuration
public class OpenApiConfig {

    public static final String SECURITY_SCHEME_NAME = "keycloak";

    /** Réponses réutilisables, référencées par les contrôleurs via @ApiResponse(ref = ...). */
    public static final String UNAUTHORIZED = "Unauthorized";
    public static final String FORBIDDEN = "Forbidden";

    /**
     * Découplé de spring.security.oauth2.resourceserver.jwt.issuer-uri par une propriété
     * dédiée, qui s'y réfère par défaut (voir application.yml). L'indirection sert aux tests :
     * OpenApiContractIT tourne contre un faux endpoint OIDC sur port aléatoire, et sans elle
     * le spec généré changerait à chaque exécution.
     */
    @Value("${app.openapi.oidc-issuer-uri}")
    private String oidcIssuerUri;

    /** URL de base vers laquelle Swagger UI envoie les requêtes (bouton Execute). */
    @Value("${app.openapi.server-url}")
    private String serverUrl;

    @Value("${app.openapi.server-description}")
    private String serverDescription;

    @Bean
    public OpenAPI demoBankOpenAPI() {

        // ⚠️ Type OAUTH2 et non OPENIDCONNECT, alors que ce dernier évitait d'écrire les URL.
        // Avec OPENIDCONNECT, Swagger UI propose TOUS les flows que la découverte de Keycloak
        // annonce (password, client_credentials, device code…) : une dizaine de formulaires,
        // dont des flows que le client swagger-ui refuse, sur un projet qui affirme « PKCE
        // partout ». OAUTH2 permet de n'en déclarer qu'un.
        // Le prix : les deux URL suivent la convention de chemins de Keycloak au lieu d'être
        // lues dans la découverte. Elles restent dérivées de l'issuer-uri, donc une seule
        // valeur à changer d'un environnement à l'autre.
        String oidcEndpoints = oidcIssuerUri + "/protocol/openid-connect";
        SecurityScheme keycloak = new SecurityScheme()
                .type(SecurityScheme.Type.OAUTH2)
                .description("""
                        Authorization Code + PKCE contre le realm demo-bank.
                        Le client swagger-ui est public : aucun secret n'est demandé.
                        """)
                .flows(new OAuthFlows().authorizationCode(new OAuthFlow()
                        .authorizationUrl(oidcEndpoints + "/auth")
                        .tokenUrl(oidcEndpoints + "/token")
                        .scopes(new Scopes().addString("openid", "Identité OIDC"))));

        // 401 et 403 sont produits par Spring Security, PAS par GlobalExceptionHandler : ils
        // partent sans corps, avec le seul en-tête WWW-Authenticate (RFC 6750). Les documenter
        // en application/problem+json décrirait une réponse que l'API n'envoie jamais.
        Header wwwAuthenticate = new Header()
                .description("Challenge Bearer (RFC 6750) : error=\"invalid_token\" ou \"insufficient_scope\"")
                .schema(new StringSchema());
        ApiResponse unauthorized = new ApiResponse()
                .description("Token absent, expiré, mal signé ou d'un autre émetteur. Corps vide.")
                .addHeaderObject("WWW-Authenticate", wwwAuthenticate);
        ApiResponse forbidden = new ApiResponse()
                .description("Token valide, mais le rôle requis manque (insufficient_scope). Corps vide.")
                .addHeaderObject("WWW-Authenticate", wwwAuthenticate);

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
                        .url(serverUrl)
                        .description(serverDescription)))
                .components(new Components()
                        .addSecuritySchemes(SECURITY_SCHEME_NAME, keycloak)
                        .addResponses(UNAUTHORIZED, unauthorized)
                        .addResponses(FORBIDDEN, forbidden))
                // Exigence globale : tous les endpoints la portent, sauf ceux qui la retirent
                // explicitement via @SecurityRequirements (cf. /public/ping).
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME));
    }
}
