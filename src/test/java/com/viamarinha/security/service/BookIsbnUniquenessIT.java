package com.viamarinha.security.service;

import com.viamarinha.security.entity.Book;
import com.viamarinha.security.exception.DuplicateIsbnException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Étape 1 du chantier docs/plan-testcontainers.md : couvrir la chaîne réelle
// Postgres (23505) -> Hibernate -> Spring Data, que BookServiceImplTest simule avec
// Mockito. Volontairement sans HTTP ni sécurité (Keycloak arrive aux étapes 2/3) :
// @DataJpaTest ne charge que la couche JPA + le bean importé explicitement, donc
// SecurityConfig / le JwtDecoder auto-configuré sur l'issuer-uri ne sont jamais
// instanciés (pas d'appel réseau vers Keycloak au démarrage du contexte).
//
// @AutoConfigureTestDatabase(NONE) : sans cette annotation, @DataJpaTest remplace la
// datasource par une base embarquée et le conteneur Testcontainers serait ignoré.
//
// ⚠️ @Transactional(NOT_SUPPORTED) : désactive le rollback automatique que @DataJpaTest
// applique par défaut (une seule transaction partagée pour toute la méthode de test).
// Constaté en écrivant ce test : avec la transaction partagée, le repository.save()
// du chemin update() ne déclenche PAS d'UPDATE synchrone (l'entité est déjà managée
// par le même EntityManager depuis le findById, Hibernate diffère le flush) — la
// violation de contrainte n'était donc jamais levée, alors qu'en production chaque
// repository.save() ouvre/committe sa propre transaction (Spring Data) et la violation
// remonte bien de façon synchrone. Sans cette annotation, ce test passait à tort.
// Conséquence : plus de rollback automatique -> nettoyage manuel par TRUNCATE, comme
// prévu pour la suite HTTP (voir plan, décision 5).
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(BookServiceImpl.class)
@Testcontainers
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BookIsbnUniquenessIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

    @Autowired
    private BookService bookService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("TRUNCATE TABLE books RESTART IDENTITY");
    }

    @Test
    void create_shouldThrowDuplicateIsbnException_whenIsbnAlreadyExistsInRealDatabase() {
        bookService.create(Book.builder()
                .title("Clean Code")
                .author("Robert C. Martin")
                .isbn("978-0132350884")
                .build());

        Book duplicate = Book.builder()
                .title("Un autre titre")
                .author("Un autre auteur")
                .isbn("978-0132350884")
                .build();

        assertThatThrownBy(() -> bookService.create(duplicate))
                .isInstanceOf(DuplicateIsbnException.class)
                .hasMessage("Un livre existe déjà avec l'ISBN : 978-0132350884")
                .hasCauseInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void update_shouldThrowDuplicateIsbnException_whenIsbnAlreadyExistsInRealDatabase() {
        Book bookToUpdate = bookService.create(Book.builder()
                .title("Clean Code")
                .author("Robert C. Martin")
                .isbn("978-0132350884")
                .build());
        bookService.create(Book.builder()
                .title("Clean Architecture")
                .author("Robert C. Martin")
                .isbn("978-0134494166")
                .build());

        Book conflictingUpdate = Book.builder()
                .title("Clean Code")
                .author("Robert C. Martin")
                .isbn("978-0134494166")
                .build();

        assertThatThrownBy(() -> bookService.update(bookToUpdate.getId(), conflictingUpdate))
                .isInstanceOf(DuplicateIsbnException.class)
                .hasMessage("Un livre existe déjà avec l'ISBN : 978-0134494166")
                .hasCauseInstanceOf(DataIntegrityViolationException.class);
    }
}
