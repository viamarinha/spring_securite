package com.viamarinha.security.api;

import com.viamarinha.security.support.JwtForger;
import com.viamarinha.security.support.LocalJwksServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Garde-fou du contrat OpenAPI.
 *
 * Le spec est versionné dans api/openapi.json parce que l'UI Angular vit dans un dépôt
 * séparé : c'est ce fichier qui traverse la frontière entre les deux repos et qui sert à
 * générer le client TypeScript. Un fichier versionné a un avantage décisif sur « le front
 * interroge le backend qui tourne » : la disparition d'un champ apparaît dans un diff au
 * moment du commit, et non le jour où le front casse.
 *
 * Encore faut-il qu'on ne puisse pas oublier de le régénérer — d'où ce test, qui compare le
 * spec produit par l'application au fichier commité et échoue s'ils divergent. La CI refuse
 * donc un contrat périmé.
 *
 * ⚠️ Pourquoi un test et non springdoc-openapi-maven-plugin : ce plugin démarre
 * l'application réelle, qui exige un PostgreSQL sur 5433 et résout son issuer-uri contre un
 * Keycloak sur 8081. Ni l'un ni l'autre n'existe sur un runner GitHub Actions. Ce test
 * réutilise au contraire le montage déjà maîtrisé de BookRbacIT (Testcontainers +
 * LocalJwksServer), donc il tourne partout.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class OpenApiContractIT {

    private static final Path SPEC_FILE = Path.of("api", "openapi.json");

    /**
     * Régénère le fichier au lieu de comparer : mvn verify -Dopenapi.regenerate=true
     */
    private static final String REGENERATE_FLAG = "openapi.regenerate";

    // @SpringBootTest charge le contexte complet, donc la couche JPA : une datasource est
    // indispensable même si ce test ne lit aucune table.
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

    // Sans issuer-uri joignable, le NimbusJwtDecoder échoue au démarrage du contexte : la
    // découverte OIDC est faite au chargement, pas au premier appel. On réutilise donc le
    // faux endpoint OIDC de l'étape 2 plutôt que de démarrer un Keycloak pour rien.
    private static final LocalJwksServer JWKS_SERVER =
            LocalJwksServer.start(JwtForger.generateSigningKey(), "/realms/demo-bank");

    /**
     * L'issuer réel est celui du faux serveur, sur port aléatoire. Mais celui qui apparaît
     * DANS le spec est figé : sans ce pin, l'URL de découverte OIDC changerait à chaque
     * exécution et la comparaison au fichier commité échouerait systématiquement.
     * Même arbitrage que le bloc `servers` figé dans OpenApiConfig.
     */
    @DynamicPropertySource
    static void oauth2Properties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", JWKS_SERVER::issuer);
        registry.add("app.openapi.oidc-issuer-uri", () -> "http://localhost:8081/realms/demo-bank");
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void apiDocs_shouldBeReachableWithoutAuthentication() throws Exception {
        // Contre-épreuve du permitAll ajouté dans SecurityConfig : sans lui,
        // .anyRequest().authenticated() renverrait 401 et Swagger UI serait inutilisable.
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());
    }

    @Test
    void swaggerUi_shouldBeReachableWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk());
    }

    @Test
    void committedSpec_shouldMatchGeneratedSpec() throws Exception {
        String generated = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        if (Boolean.getBoolean(REGENERATE_FLAG)) {
            writeSpec(generated);
            return;
        }

        assertThat(SPEC_FILE)
                .as("le contrat versionné doit exister — le générer avec "
                        + "mvn verify -D" + REGENERATE_FLAG + "=true")
                .exists();

        String committed = Files.readString(SPEC_FILE, StandardCharsets.UTF_8);

        assertThat(normalize(generated))
                .as("""
                        Le contrat OpenAPI a changé mais api/openapi.json n'a pas été régénéré.
                        Le client TypeScript du repo Angular serait généré depuis un contrat périmé.
                        Régénérer avec : mvn verify -D%s=true
                        """.formatted(REGENERATE_FLAG))
                .isEqualTo(normalize(committed));
    }

    private static void writeSpec(String generated) throws IOException {
        Files.createDirectories(SPEC_FILE.getParent());
        // Newline final : sans lui git signale « \ No newline at end of file » a chaque diff.
        Files.writeString(SPEC_FILE, generated + "\n", StandardCharsets.UTF_8);
    }

    /**
     * Neutralise les fins de ligne : le fichier est commité sur un poste Windows et relu sur
     * un runner Linux. Sans ça, le test échouerait en CI pour une raison sans rapport avec
     * le contrat.
     */
    private static String normalize(String json) {
        return json.replace("\r\n", "\n").strip();
    }
}
