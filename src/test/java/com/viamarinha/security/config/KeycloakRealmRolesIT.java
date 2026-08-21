package com.viamarinha.security.config;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.viamarinha.security.dto.BookRequest;
import com.viamarinha.security.entity.Book;
import com.viamarinha.security.repository.BookRepository;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.ObjectMapper;

import java.text.ParseException;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Étape 3 du chantier docs/plan-testcontainers.md — le SEUL test à démarrer un vrai
// Keycloak, et il ne couvre qu'un risque, celui que l'étape 2 ne peut pas couvrir.
//
// BookRbacIT forge ses propres tokens : il teste donc le code contre *notre idée* de ce
// que Keycloak émet. Si le realm cessait de publier les rôles dans realm_access.roles
// (mapper de rôles supprimé, client scope `roles` retiré, composite ADMIN -> USER cassé),
// BookRbacIT resterait vert et la production tomberait en 403. C'est ce contrat
// realm <-> KeycloakRealmRoleConverter que cette classe vérifie, avec un token réellement
// émis par Keycloak.
//
// Tout le reste (signature invalide, exp, iss, claim malformé) reste en JWT forgé : ces
// cas-là, un vrai Keycloak refuserait justement de les produire, et payer un démarrage de
// conteneur par scénario n'apporterait rien (plan, décision 2).
//
// ⚠️ Le realm est importé depuis src/test/resources/keycloak/demo-bank-test-realm.json,
// PAS depuis keycloak/demo-bank-realm.json qui est gitignoré (il porte le client_secret
// en clair) — un test pointant dessus passerait en local et échouerait sur un clone neuf
// ou en CI (plan, décision 3). Le realm de test n'a aucun secret : son client est public,
// donc le password grant n'en réclame pas.
//
// ⚠️ Pas de module Testcontainers Keycloak : les modules tiers (dasniko) sont écrits
// contre l'API Testcontainers 1.x, incompatible avec la 2.x utilisée ici (voir le renommage
// des modules noté dans le plan). GenericContainer fait le travail sans dépendance en plus.
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class KeycloakRealmRolesIT {

    private static final String REALM = "demo-bank-test";
    private static final String CLIENT_ID = "spring-api-client";
    private static final int KEYCLOAK_PORT = 8080;

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

    // Même image et même tag qu'en dev (plan, décision 6), mais conteneur distinct : le
    // keycloak-local du poste n'est ni démarré ni modifié par la suite de tests.
    //
    // ⚠️ Volontairement SANS @Container, contrairement au conteneur Postgres : démarré à la
    // main dans le bloc statique ci-dessous. Avec @Container, ce test échouait en
    // « Mapped port can only be obtained after the container is started ».
    // Cause : le projet fixe junit.jupiter.testinstance.lifecycle.default=per_class. En
    // PER_CLASS, JUnit instancie la classe de test AVANT les callbacks beforeAll, donc
    // SpringExtension.postProcessTestInstance charge le contexte Spring — et résout
    // l'issuer-uri ci-dessous — avant que TestcontainersExtension.beforeAll n'ait démarré
    // quoi que ce soit. Un bloc statique, lui, s'exécute au chargement de la classe : il
    // précède forcément tout callback, quelle que soit la lifecycle.
    // Postgres échappe au piège pour une autre raison : @ServiceConnection délègue son
    // démarrage au cycle de vie de Spring Boot, pas à l'extension JUnit.
    // BookRbacIT y échappait aussi : son @DynamicPropertySource ne lit pas un conteneur
    // mais LocalJwksServer, un champ statique déjà initialisé.
    // Ryuk se charge de l'arrêt en fin de build, comme pour un conteneur annoté.
    static final GenericContainer<?> keycloak =
            new GenericContainer<>(DockerImageName.parse("quay.io/keycloak/keycloak:26.6.4"))
                    .withExposedPorts(KEYCLOAK_PORT)
                    .withCopyFileToContainer(
                            MountableFile.forClasspathResource("keycloak/demo-bank-test-realm.json"),
                            "/opt/keycloak/data/import/demo-bank-test-realm.json")
                    .withCommand("start-dev", "--import-realm")
                    // L'endpoint de découverte OIDC est le vrai signal de disponibilité :
                    // le port écoute avant que l'import du realm soit terminé.
                    .waitingFor(Wait.forHttp("/realms/" + REALM + "/.well-known/openid-configuration")
                            .forPort(KEYCLOAK_PORT)
                            .forStatusCode(200)
                            .withStartupTimeout(Duration.ofMinutes(3)));

    static {
        keycloak.start();
    }

    // ⚠️ Keycloak dérive le claim `iss` de l'URL de la requête (aucun KC_HOSTNAME fixé ici).
    // L'issuer-uri de Spring et l'URL d'où l'on récupère le token doivent donc être
    // construits à partir des mêmes host/port mappés, sinon la validation de `iss` échoue
    // en 401 sans que le realm y soit pour quoi que ce soit.
    private static String issuerUri() {
        return "http://" + keycloak.getHost() + ":" + keycloak.getMappedPort(KEYCLOAK_PORT)
                + "/realms/" + REALM;
    }

    @DynamicPropertySource
    static void oauth2Properties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", KeycloakRealmRolesIT::issuerUri);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long existingBookId;

    // Pas de @Transactional : nettoyage explicite, conforme à la décision 5 du plan.
    @BeforeEach
    void resetDatabase() {
        jdbcTemplate.execute("TRUNCATE TABLE books RESTART IDENTITY");
        existingBookId = bookRepository.save(Book.builder()
                .title("Clean Code")
                .author("Robert C. Martin")
                .isbn("978-0132350884")
                .build()).getId();
    }

    @Test
    void realm_shouldEmitCompositeAdminRolesInRealmAccess() throws ParseException {
        JWTClaimsSet claims = SignedJWT.parse(passwordGrantToken("andriy")).getJWTClaimsSet();

        assertThat(claims.getIssuer()).isEqualTo(issuerUri());

        Map<String, Object> realmAccess = claims.getJSONObjectClaim("realm_access");
        assertThat(realmAccess)
                .as("le realm doit publier les rôles dans realm_access, sinon le converter n'a rien à mapper")
                .isNotNull();

        // ADMIN est composite : demander ADMIN à Keycloak doit ramener USER avec lui.
        // C'est l'hypothèse sur laquelle repose la règle hasRole("USER") pour un admin.
        // asInstanceOf(list) vérifie au passage que `roles` est bien une collection — le
        // converter l'exige (instanceof Collection), sinon il ne mappe aucun rôle.
        assertThat(realmAccess.get("roles"))
                .asInstanceOf(InstanceOfAssertFactories.list(String.class))
                .contains("USER", "ADMIN");
    }

    @Test
    void update_shouldReturn200_withARealAdminTokenIssuedByKeycloak() throws Exception {
        BookRequest request = new BookRequest("Titre modifié", "Robert C. Martin", "978-0132350884");

        mockMvc.perform(put("/api/books/{id}", existingBookId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + passwordGrantToken("andriy"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Titre modifié"));
    }

    @Test
    void update_shouldReturn403_withARealUserOnlyTokenIssuedByKeycloak() throws Exception {
        // Contre-épreuve indispensable : sans elle, un token vide ou mal récupéré ferait
        // aussi échouer le test précédent, mais rien ne prouverait que les rôles émis sont
        // *discriminants*. marie est authentifiée par le même realm et bloquée sur PUT.
        BookRequest request = new BookRequest("Titre modifié", "Robert C. Martin", "978-0132350884");

        mockMvc.perform(put("/api/books/{id}", existingBookId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + passwordGrantToken("marie"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------------------- helpers

    /**
     * Password grant (Direct Access Grants) contre le conteneur. Déprécié en OAuth 2.1 et
     * réservé au dev local — mais c'est le seul flow scriptable sans navigateur, et le
     * conteneur est jetable. La migration vers authorization_code + PKCE (travail restant
     * n° 2 de CLAUDE.md) ne concerne pas ce test : ce qu'on vérifie ici, c'est le contenu
     * du token, pas la façon de l'obtenir.
     */
    private static String passwordGrantToken(String username) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "password");
        form.add("client_id", CLIENT_ID);
        form.add("username", username);
        form.add("password", "password");

        Map<?, ?> response = RestClient.create()
                .post()
                .uri(issuerUri() + "/protocol/openid-connect/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class);

        if (response == null || response.get("access_token") == null) {
            throw new IllegalStateException("Keycloak n'a pas renvoyé d'access_token pour " + username);
        }
        return (String) response.get("access_token");
    }
}
