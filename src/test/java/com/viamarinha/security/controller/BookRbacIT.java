package com.viamarinha.security.controller;

import com.nimbusds.jose.jwk.RSAKey;
import com.viamarinha.security.entity.Book;
import com.viamarinha.security.repository.BookRepository;
import com.viamarinha.security.support.JwtForger;
import com.viamarinha.security.support.LocalJwksServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Étape 2 du chantier docs/plan-testcontainers.md : couvrir de bout en bout la chaîne
// token signé -> validation (signature, iss, exp) -> KeycloakRealmRoleConverter ->
// AuthorizationFilter -> règles de SecurityConfig, que BookControllerTest court-circuite
// en injectant directement les authorities via jwt().authorities(...).
//
// Ici aucun post-processor de spring-security-test : chaque requête porte un vrai en-tête
// Authorization: Bearer <jwt signé>, décodé par le NimbusJwtDecoder auto-configuré qui va
// réellement chercher la clé publique sur le JWKS exposé par LocalJwksServer.
//
// ⚠️ Le plan annonçait « il faut passer par du vrai HTTP (RANDOM_PORT), sinon la chaîne de
// filtres n'est pas traversée ». C'est inexact : @AutoConfigureMockMvc branche
// springSecurityFilterChain devant le DispatcherServlet, donc tous les filtres de sécurité
// sont bien exécutés. MockMvc évite au passage le piège du thread séparé (décision 5) et
// démarre plus vite. Un vrai conteneur servlet ne changerait rien à ce qui est testé ici.
//
// Le conteneur Postgres reste nécessaire : @SpringBootTest charge le contexte complet,
// donc la couche JPA. C'est le conteneur *Keycloak* que cette étape évite (étape 3).
//
// ---------------------------------------------------------------------------------------
// Étape 4 : la matrice rôle × action est partie en Gherkin, dans
// src/test/resources/features/books-rbac.feature. Ne restent ici que les cas qui n'ont pas
// de formulation métier : ce qui se joue avant le RBAC, dans la validation du token.
//
// ⚠️ Les DEUX verts restants sont délibérés, ne pas les migrer « pour finir le travail ».
// Sans eux cette classe ne contiendrait plus que des échecs attendus — et un JWKS jamais
// joint (URL cassée, serveur non démarré) la laisserait entièrement verte, tous les cas
// tombant en 401 pour la mauvaise raison. La coexistence d'au moins un 200 et des 401 est
// ce qui prouve que la chaîne est réellement exercée :
//   - findAll avec le rôle USER -> 200 : le JWKS répond et le converter mappe
//   - /api/hello sans aucun rôle -> 200 : distingue .anyRequest().authenticated()
//     d'une règle hasRole, avec le même token que le 403 sur /api/books
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class BookRbacIT {

    // Clé publiée dans le JWKS : les tokens qu'elle signe sont acceptés.
    private static final RSAKey SIGNING_KEY = JwtForger.generateSigningKey();
    // Clé jamais publiée : sert à prouver que la signature est réellement vérifiée.
    private static final RSAKey UNPUBLISHED_KEY = JwtForger.generateSigningKey();

    private static final LocalJwksServer JWKS_SERVER =
            LocalJwksServer.start(SIGNING_KEY, "/realms/demo-bank");

    private static final JwtForger FORGER = new JwtForger(SIGNING_KEY, JWKS_SERVER.issuer());
    private static final JwtForger FORGER_WITH_UNPUBLISHED_KEY =
            new JwtForger(UNPUBLISHED_KEY, JWKS_SERVER.issuer());
    // Même clé de signature, mais un autre issuer : isole la vérification de `iss` de
    // celle de la signature.
    private static final JwtForger FORGER_WITH_WRONG_ISSUER =
            new JwtForger(SIGNING_KEY, "http://localhost:9999/realms/autre-realm");

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

    // Le port du faux serveur OIDC n'est connu qu'à son démarrage : l'issuer-uri doit donc
    // être injecté à l'exécution, comme le port du conteneur Postgres (plan, décision 6).
    @DynamicPropertySource
    static void oauth2Properties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", JWKS_SERVER::issuer);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    // Pas de @Transactional : nettoyage explicite, conforme à la décision 5 du plan.
    @BeforeEach
    void resetDatabase() {
        jdbcTemplate.execute("TRUNCATE TABLE books RESTART IDENTITY");
        bookRepository.save(Book.builder()
                .title("Clean Code")
                .author("Robert C. Martin")
                .isbn("978-0132350884")
                .build());
    }

    // ------------------------------------------------- 401 : validation du token lui-même

    @Test
    void publicEndpoint_shouldReturn200_withoutAnyToken() throws Exception {
        mockMvc.perform(get("/public/ping"))
                .andExpect(status().isOk())
                .andExpect(content().string("Public OK"));
    }

    @Test
    void findAll_shouldReturn401_whenTokenIsAbsent() throws Exception {
        mockMvc.perform(get("/api/books"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void findAll_shouldReturn401_whenSignedByAKeyAbsentFromJwks() throws Exception {
        // Claims parfaitement valides, mais la clé publique correspondante n'est pas
        // publiée : sans vérification de signature, ce token passerait en ADMIN.
        mockMvc.perform(authenticatedGet(FORGER_WITH_UNPUBLISHED_KEY.tokenWithRoles("USER", "ADMIN")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void findAll_shouldReturn401_whenTokenIsExpired() throws Exception {
        mockMvc.perform(authenticatedGet(FORGER.expiredToken("USER")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void findAll_shouldReturn401_whenIssuerIsNotTheConfiguredRealm() throws Exception {
        // Signature valide (même clé), seul `iss` diffère : un token émis par un autre
        // realm ne doit pas ouvrir cette API.
        mockMvc.perform(authenticatedGet(FORGER_WITH_WRONG_ISSUER.tokenWithRoles("USER")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void findAll_shouldReturn401_whenTokenIsNotAJwt() throws Exception {
        mockMvc.perform(get("/api/books").header(HttpHeaders.AUTHORIZATION, "Bearer pas-un-jwt"))
                .andExpect(status().isUnauthorized());
    }

    // ------------------------------------- 403 : token valide, rôles absents ou inexploitables

    @Test
    void findAll_shouldReturn403_whenTokenCarriesNoRealmAccess() throws Exception {
        // Authentifié (401 écarté) mais sans rôle : la distinction 401/403 se joue ici.
        mockMvc.perform(authenticatedGet(FORGER.tokenWithoutRoles()))
                .andExpect(status().isForbidden());
    }

    @Test
    void findAll_shouldReturn403_whenRealmAccessRolesIsMalformed() throws Exception {
        // Branche défensive du converter, vérifiée de bout en bout : un claim malformé ne
        // doit pas casser l'authentification (donc pas de 500), juste ne produire aucun rôle.
        mockMvc.perform(authenticatedGet(FORGER.tokenWithMalformedRoles()))
                .andExpect(status().isForbidden());
    }

    @Test
    void authenticatedEndpointWithoutRoleRequirement_shouldReturn200_withoutAnyRealmRole() throws Exception {
        // /api/hello ne tombe sur aucune règle hasRole : .anyRequest().authenticated()
        // suffit. Le même token qui prend 403 sur /api/books passe donc ici.
        mockMvc.perform(authenticatedGet("/api/hello", FORGER.tokenWithoutRoles()))
                .andExpect(status().isOk())
                .andExpect(content().string("Bonjour andriy"));
    }

    // ------------------------------------------- Verts de contrôle (voir l'en-tête de classe)

    @Test
    void findAll_shouldReturn200_whenRealmRoleUserIsMappedToRoleUser() throws Exception {
        // Preuve que realm_access.roles a bien traversé le converter jusqu'à hasRole("USER").
        mockMvc.perform(authenticatedGet(FORGER.tokenWithRoles("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Clean Code"));
    }

    // ---------------------------------------------------------------------------- helpers

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static MockHttpServletRequestBuilder authenticatedGet(String token) {
        return authenticatedGet("/api/books", token);
    }

    private static MockHttpServletRequestBuilder authenticatedGet(String path, String token) {
        return get(path).header(HttpHeaders.AUTHORIZATION, bearer(token));
    }
}
