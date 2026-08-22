package com.viamarinha.security.cucumber;

import com.viamarinha.security.dto.BookRequest;
import com.viamarinha.security.entity.Book;
import com.viamarinha.security.repository.BookRepository;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Glue des scénarios de src/test/resources/features/books-rbac.feature.
 *
 * <p>⚠️ Les annotations sont les anglaises ({@code @Given}/{@code @When}/{@code @Then})
 * alors que le Gherkin est en français : les deux langues sont indépendantes. Cucumber
 * confronte le texte du pas à l'expression de l'annotation, sans se soucier du mot-clé
 * qui le précède dans le fichier. Les variantes localisées
 * ({@code io.cucumber.java.fr.Etantdonne}...) existent, mais n'apportent rien ici et
 * multiplieraient les noms à orthographier exactement.
 *
 * <p>cucumber-spring fait de cette classe un bean de portée {@code cucumber-glue},
 * réinstancié à chaque scénario : les champs ci-dessous portent donc l'état d'un seul
 * scénario, sans fuite vers le suivant.
 */
public class BookRbacStepDefinitions {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long existingBookId;
    private String token;
    private ResultActions response;

    // Nettoyage explicite plutôt que @Transactional, conforme à la décision 5 du plan.
    // Un hook @Before Cucumber, pas un @BeforeEach JUnit : ce dernier serait ignoré, la
    // classe n'étant pas exécutée par le moteur Jupiter.
    @Before
    public void resetDatabase() {
        jdbcTemplate.execute("TRUNCATE TABLE books RESTART IDENTITY");
    }

    @Given("un livre existant {string}")
    public void unLivreExistant(String titre) {
        existingBookId = bookRepository.save(Book.builder()
                .title(titre)
                .author("Robert C. Martin")
                .isbn("978-0132350884")
                .build()).getId();
    }

    @Given("un utilisateur portant les rôles {string}")
    public void unUtilisateurPortantLesRoles(String roles) {
        // « USER,ADMIN » traduit le composite Keycloak : demander ADMIN ramène USER avec
        // lui, donc un admin porte toujours les deux rôles dans realm_access.roles.
        token = CucumberSpringConfiguration.FORGER.tokenWithRoles(roles.split(","));
    }

    @When("il tente de {string}")
    public void ilTenteDe(String action) throws Exception {
        response = switch (action) {
            case "lister les livres" -> mockMvc.perform(get("/api/books")
                    .header(HttpHeaders.AUTHORIZATION, bearer()));

            case "créer un livre" -> mockMvc.perform(post("/api/books")
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new BookRequest(
                            "Clean Architecture", "Robert C. Martin", "978-0134494166"))));

            case "modifier le livre" -> mockMvc.perform(put("/api/books/{id}", existingBookId)
                    .header(HttpHeaders.AUTHORIZATION, bearer())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(new BookRequest(
                            "Titre modifié", "Robert C. Martin", "978-0132350884"))));

            case "supprimer le livre" -> mockMvc.perform(delete("/api/books/{id}", existingBookId)
                    .header(HttpHeaders.AUTHORIZATION, bearer()));

            // Un libellé inconnu dans la table d'exemples doit casser bruyamment : sans
            // ce défaut, le pas ne ferait rien et le scénario suivant échouerait sur un
            // `response` nul, loin de la vraie cause.
            default -> throw new IllegalArgumentException("Action non reconnue : " + action);
        };
    }

    @Then("le serveur répond {int}")
    public void leServeurRepond(int statut) throws Exception {
        response.andExpect(status().is(statut));
    }

    private String bearer() {
        return "Bearer " + token;
    }
}
