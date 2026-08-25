package com.viamarinha.security.controller;

import com.viamarinha.security.config.SecurityConfig;
import com.viamarinha.security.dto.BookRequest;
import com.viamarinha.security.dto.BookResponse;
import com.viamarinha.security.entity.Book;
import com.viamarinha.security.exception.BookNotFoundException;
import com.viamarinha.security.exception.DuplicateIsbnException;
import com.viamarinha.security.mapper.BookMapper;
import com.viamarinha.security.service.BookService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// SecurityConfig est importée explicitement : @WebMvcTest ne charge pas les @Configuration
// applicatives, or c'est elle qui porte la protection JWT et les règles RBAC sur /api/**.
@WebMvcTest(BookController.class)
@Import(SecurityConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class BookControllerTest {

    // .authorities(...) remplace les authorities par défaut du post-processor jwt().
    // On fournit donc directement le résultat attendu de KeycloakRealmRoleConverter,
    // ce qui isole ce test du mapping des rôles (couvert par KeycloakRealmRoleConverterTest).
    private static final SimpleGrantedAuthority ROLE_USER = new SimpleGrantedAuthority("ROLE_USER");
    private static final SimpleGrantedAuthority ROLE_ADMIN = new SimpleGrantedAuthority("ROLE_ADMIN");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private BookService bookService;

    // BookMapper est mocké ici : ce test isole le contrôleur (routage HTTP, statuts,
    // validation, RBAC). La logique de mapping réelle est vérifiée dans BookMapperTest.
    @MockitoBean
    private BookMapper bookMapper;

    // Remplace le JwtDecoder auto-configuré (qui appellerait Keycloak au démarrage du
    // contexte) : .with(jwt()) n'a de toute façon pas besoin d'un vrai décodeur.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private Book book;
    private BookRequest bookRequest;
    private BookResponse bookResponse;

    @BeforeEach
    void setUp() {
        book = Book.builder()
                .id(1L)
                .title("Clean Code")
                .author("Robert C. Martin")
                .isbn("978-0132350884")
                .build();

        bookRequest = new BookRequest("Clean Code", "Robert C. Martin", "978-0132350884");
        bookResponse = new BookResponse(1L, "Clean Code", "Robert C. Martin", "978-0132350884");
    }

    // ---------------------------------------------------------------- lecture (USER)

    @Test
    void findAll_shouldReturnBookList() throws Exception {
        when(bookService.findAll()).thenReturn(List.of(book));
        when(bookMapper.toResponse(book)).thenReturn(bookResponse);

        mockMvc.perform(get("/api/books").with(jwt().authorities(ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$[0].title").value("Clean Code"))
                .andExpect(jsonPath("$[0].isbn").value("978-0132350884"));
    }

    @Test
    void findAll_shouldReturn401_whenNotAuthenticated() throws Exception {
        mockMvc.perform(get("/api/books"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void findAll_shouldReturn403_whenAuthenticatedWithoutRole() throws Exception {
        // Authentifié mais aucun rôle : le 401 (qui es-tu ?) et le 403 (as-tu le droit ?)
        // sont deux échecs distincts.
        mockMvc.perform(get("/api/books").with(jwt()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(bookService);
    }

    @Test
    void findById_shouldReturnBook_whenBookExists() throws Exception {
        when(bookService.findById(1L)).thenReturn(book);
        when(bookMapper.toResponse(book)).thenReturn(bookResponse);

        mockMvc.perform(get("/api/books/{id}", 1L).with(jwt().authorities(ROLE_USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.author").value("Robert C. Martin"));
    }

    @Test
    void findById_shouldReturn404_whenBookDoesNotExist() throws Exception {
        when(bookService.findById(eq(99L)))
                .thenThrow(new BookNotFoundException(99L));

        mockMvc.perform(get("/api/books/{id}", 99L).with(jwt().authorities(ROLE_USER)))
                .andExpect(status().isNotFound())
                // Le type de media prouve qu'on est bien sur un ProblemDetail, et pas sur un
                // JSON qui aurait par hasard une clé "detail".
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Livre introuvable"))
                .andExpect(jsonPath("$.detail").value("Book not found with id: 99"));
    }

    @Test
    void findById_shouldReturn200_whenUserIsAdmin() throws Exception {
        // ADMIN est composite côté Keycloak (il inclut USER), donc un administrateur
        // porte les deux authorities et passe les règles hasRole("USER").
        when(bookService.findById(1L)).thenReturn(book);
        when(bookMapper.toResponse(book)).thenReturn(bookResponse);

        mockMvc.perform(get("/api/books/{id}", 1L).with(jwt().authorities(ROLE_USER, ROLE_ADMIN)))
                .andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- création (USER)

    @Test
    void create_shouldReturn201_whenBookIsValid() throws Exception {
        when(bookMapper.toEntity(any(BookRequest.class))).thenReturn(book);
        when(bookService.create(book)).thenReturn(book);
        when(bookMapper.toResponse(book)).thenReturn(bookResponse);

        mockMvc.perform(post("/api/books")
                        .with(jwt().authorities(ROLE_USER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bookRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Clean Code"));
    }

    @Test
    void create_shouldReturn400_whenTitleIsBlank() throws Exception {
        BookRequest invalidRequest = new BookRequest("", "Robert C. Martin", "978-0132350884");

        mockMvc.perform(post("/api/books")
                        .with(jwt().authorities(ROLE_USER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Requête invalide"))
                .andExpect(jsonPath("$.errors.title").value("Le titre est obligatoire"));

        verify(bookService, never()).create(any());
    }

    @Test
    void create_shouldReturn409_whenIsbnAlreadyExists() throws Exception {
        when(bookMapper.toEntity(any(BookRequest.class))).thenReturn(book);
        when(bookService.create(book)).thenThrow(new DuplicateIsbnException(
                "978-0132350884", new DataIntegrityViolationException("unique constraint")));

        mockMvc.perform(post("/api/books")
                        .with(jwt().authorities(ROLE_USER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bookRequest)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Un livre existe déjà avec l'ISBN : 978-0132350884"));
    }

    @Test
    void create_shouldReturn403_whenAuthenticatedWithoutRole() throws Exception {
        mockMvc.perform(post("/api/books")
                        .with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bookRequest)))
                .andExpect(status().isForbidden());

        verifyNoInteractions(bookService);
    }

    // ---------------------------------------------------------------- update (ADMIN)

    @Test
    void update_shouldReturn200_whenBookIsValid() throws Exception {
        BookRequest updateRequest = new BookRequest("Clean Architecture", "Robert C. Martin", "978-0134494166");
        Book updatedBook = Book.builder()
                .id(1L)
                .title("Clean Architecture")
                .author("Robert C. Martin")
                .isbn("978-0134494166")
                .build();
        BookResponse updatedResponse = new BookResponse(1L, "Clean Architecture", "Robert C. Martin", "978-0134494166");

        when(bookMapper.toEntity(any(BookRequest.class))).thenReturn(updatedBook);
        when(bookService.update(eq(1L), any(Book.class))).thenReturn(updatedBook);
        when(bookMapper.toResponse(updatedBook)).thenReturn(updatedResponse);

        mockMvc.perform(put("/api/books/{id}", 1L)
                        .with(jwt().authorities(ROLE_USER, ROLE_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Clean Architecture"))
                .andExpect(jsonPath("$.isbn").value("978-0134494166"));
    }

    @Test
    void update_shouldReturn400_whenTitleIsBlank() throws Exception {
        BookRequest invalidRequest = new BookRequest("", "Robert C. Martin", "978-0132350884");

        mockMvc.perform(put("/api/books/{id}", 1L)
                        .with(jwt().authorities(ROLE_USER, ROLE_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Requête invalide"))
                .andExpect(jsonPath("$.errors.title").value("Le titre est obligatoire"));

        verify(bookService, never()).update(any(), any());
    }

    @Test
    void update_shouldReturn404_whenBookDoesNotExist() throws Exception {
        when(bookMapper.toEntity(any(BookRequest.class))).thenReturn(book);
        when(bookService.update(eq(99L), any(Book.class)))
                .thenThrow(new BookNotFoundException(99L));

        mockMvc.perform(put("/api/books/{id}", 99L)
                        .with(jwt().authorities(ROLE_USER, ROLE_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bookRequest)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Book not found with id: 99"));
    }

    @Test
    void update_shouldReturn409_whenIsbnAlreadyExists() throws Exception {
        when(bookMapper.toEntity(any(BookRequest.class))).thenReturn(book);
        when(bookService.update(eq(1L), any(Book.class))).thenThrow(new DuplicateIsbnException(
                "978-0132350884", new DataIntegrityViolationException("unique constraint")));

        mockMvc.perform(put("/api/books/{id}", 1L)
                        .with(jwt().authorities(ROLE_USER, ROLE_ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bookRequest)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Un livre existe déjà avec l'ISBN : 978-0132350884"));
    }

    @Test
    void update_shouldReturn403_whenUserIsNotAdmin() throws Exception {
        // marie (USER seul) ne doit pas pouvoir modifier un livre existant.
        mockMvc.perform(put("/api/books/{id}", 1L)
                        .with(jwt().authorities(ROLE_USER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bookRequest)))
                .andExpect(status().isForbidden());

        verifyNoInteractions(bookService);
    }

    // ---------------------------------------------------------------- delete (ADMIN)

    @Test
    void delete_shouldReturn204_whenBookExists() throws Exception {
        doNothing().when(bookService).delete(1L);

        mockMvc.perform(delete("/api/books/{id}", 1L).with(jwt().authorities(ROLE_USER, ROLE_ADMIN)))
                .andExpect(status().isNoContent());

        verify(bookService, times(1)).delete(1L);
    }

    @Test
    void delete_shouldReturn404_whenBookDoesNotExist() throws Exception {
        doThrow(new BookNotFoundException(99L)).when(bookService).delete(99L);

        mockMvc.perform(delete("/api/books/{id}", 99L).with(jwt().authorities(ROLE_USER, ROLE_ADMIN)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Book not found with id: 99"));
    }

    @Test
    void delete_shouldReturn401_whenNotAuthenticated() throws Exception {
        mockMvc.perform(delete("/api/books/{id}", 1L))
                .andExpect(status().isUnauthorized());

        verify(bookService, never()).delete(any());
    }

    @Test
    void delete_shouldReturn403_whenUserIsNotAdmin() throws Exception {
        // Le cas central du RBAC : marie est bien authentifiée, mais la suppression
        // reste réservée à ADMIN.
        mockMvc.perform(delete("/api/books/{id}", 1L).with(jwt().authorities(ROLE_USER)))
                .andExpect(status().isForbidden());

        verifyNoInteractions(bookService);
    }
}
