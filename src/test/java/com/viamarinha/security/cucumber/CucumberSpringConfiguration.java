package com.viamarinha.security.cucumber;

import com.nimbusds.jose.jwk.RSAKey;
import com.viamarinha.security.support.JwtForger;
import com.viamarinha.security.support.LocalJwksServer;
import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Configuration du contexte Spring pour les scénarios Cucumber (étape 4 du chantier
 * docs/plan-testcontainers.md). Cette classe ne porte aucun test : {@code cucumber-spring}
 * la repère par {@link CucumberContextConfiguration} et démarre le contexte décrit ici
 * pour toute la suite.
 *
 * <p>Le câblage reprend celui de {@code BookRbacIT} — mêmes JWT forgés, même faux JWKS —
 * parce que les scénarios migrés en Gherkin sont exactement ceux qui en sortent : la
 * matrice rôle × action. Ce qui reste en Java là-bas, ce sont les cas cryptographiques
 * (clé non publiée, mauvais {@code iss}, expiration), qui ne s'exprimeraient pas en
 * langage métier.
 */
@CucumberContextConfiguration
@SpringBootTest
@AutoConfigureMockMvc
public class CucumberSpringConfiguration {

    private static final RSAKey SIGNING_KEY = JwtForger.generateSigningKey();

    private static final LocalJwksServer JWKS_SERVER =
            LocalJwksServer.start(SIGNING_KEY, "/realms/demo-bank");

    /** Partagé avec les step definitions, qui n'ont pas d'autre moyen d'y accéder. */
    static final JwtForger FORGER = new JwtForger(SIGNING_KEY, JWKS_SERVER.issuer());

    // ⚠️ Ni @Testcontainers ni @Container ici, contrairement aux trois autres *IT :
    // ce sont des extensions JUnit *Jupiter*, or les scénarios tournent sous le moteur
    // Cucumber, qui n'exécute aucune extension Jupiter. Annotés, ces conteneurs ne
    // démarreraient tout simplement jamais.
    // Le bloc statique ci-dessous est donc obligatoire, et non un choix de style — c'est
    // la même conclusion qu'à l'étape 3 (KeycloakRealmRolesIT), atteinte par un autre
    // chemin : là c'était l'ordre des callbacks en lifecycle PER_CLASS, ici c'est le
    // moteur d'exécution lui-même.
    // @ServiceConnection, en revanche, fonctionne : il relève du TestContext Framework,
    // que cucumber-spring utilise comme n'importe quel test Spring.
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void oauth2Properties(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", JWKS_SERVER::issuer);
    }
}
