package com.viamarinha.security.migration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

// Chantier Flyway (2026-09-17). Ce que cette classe prouve, et que rien d'autre ne prouvait :
// sur une base VIERGE, le schéma est monté par db/migration et non par Hibernate, et il
// correspond aux entités.
//
// Le conteneur Testcontainers démarre sans aucune table : c'est exactement la situation
// d'un premier déploiement sur Azure, et c'est précisément celle qui manquait au projet.
// Jusqu'ici la base de dev portait un schéma créé par `ddl-auto: update` des mois plus tôt,
// donc aucun test ne pouvait distinguer « le schéma est correct » de « le schéma était
// déjà là ».
//
// ⚠️ Le simple démarrage du contexte est déjà une assertion : `ddl-auto: validate` fait
// échouer le contexte si une colonne manque. D'où le premier test, qui vérifie que ce mode
// est bien actif — sans lui, cette classe resterait verte même si Flyway ne faisait rien et
// qu'Hibernate recréait tout, c'est-à-dire verte pour la mauvaise raison.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class FlywaySchemaIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Environment environment;

    // Le vert de contrôle de la classe. Si ddl-auto repassait à `update`, les deux autres
    // tests continueraient de passer alors qu'ils ne prouveraient plus rien : Hibernate
    // créerait le schéma lui-même et la concordance entités <-> tables serait tautologique.
    @Test
    void hibernateValideLeSchemaSansLeCreer() {
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
    }

    // Que le contexte ait démarré prouve déjà que `books` existe et concorde avec l'entité.
    // Ce test prouve en plus QUI l'a créée : l'historique Flyway, absent si le schéma venait
    // d'ailleurs.
    @Test
    void flywayAAppliqueLaMigrationInitialeSurUneBaseVierge() {
        List<Map<String, Object>> historique = jdbcTemplate.queryForList(
                "SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank");

        assertThat(historique).hasSize(1);
        assertThat(historique.getFirst())
                .containsEntry("version", "1")
                .containsEntry("description", "create books table")
                .containsEntry("success", true);
    }

    // La contrainte d'unicité sur l'ISBN est ce sur quoi repose le 409 de l'API
    // (cf. BookIsbnUniquenessIT). Hibernate ne la vérifie pas en mode `validate` : il
    // regarde les tables, les colonnes et leurs types, pas les contraintes. Elle pouvait
    // donc disparaître de la migration sans qu'aucun démarrage n'échoue.
    //
    // Le nom est assorti : la migration la baptise `uk_books_isbn` là où `ddl-auto: update`
    // produisait un hash (`ukkibbepcitr0a3cpk3rfr7nihn`). C'est ce nom que PostgreSQL
    // affichera dans l'erreur 23505.
    @Test
    void laContrainteDUniciteSurIsbnEstCelleDeLaMigration() {
        List<String> contraintes = jdbcTemplate.queryForList(
                "SELECT conname FROM pg_constraint WHERE conrelid = 'books'::regclass AND contype = 'u'",
                String.class);

        assertThat(contraintes).containsExactly("uk_books_isbn");
    }
}
