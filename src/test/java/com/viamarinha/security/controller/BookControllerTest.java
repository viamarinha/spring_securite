package com.viamarinha.security.controller;

import com.viamarinha.security.config.SecurityConfig;
import com.viamarinha.security.entity.Book;
import com.viamarinha.security.exception.BookNotFoundException;
import com.viamarinha.security.service.BookService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// SecurityConfig est importée explicitement : @WebMvcTest ne charge pas les @Configuration
// applicatives, or c'est elle qui active la protection JWT sur /api/**.
@WebMvcTest(BookController.class)
@Import(SecurityConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class BookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private BookService bookService;

    // Remplace le JwtDecoder auto-configuré (qui appellerait Keycloak au démarrage du
    // contexte) : .with(jwt()) n'a de toute façon pas besoin d'un vrai décodeur.
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private Book book;

    @BeforeEach
    void setUp() {
        book = Book.builder()
                .id(1L)
                .title("Clean Code")
                .author("Robert C. Martin")
                .isbn("978-0132350884")
                .build();
    }

    @Test
    void findAll_shouldReturnBookList() throws Exception {
        when(bookService.findAll()).thenReturn(List.of(book));

        mockMvc.perform(get("/api/books").with(jwt()))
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
    void create_shouldReturn201_whenBookIsValid() throws Exception {
        when(bookService.create(any(Book.class))).thenReturn(book);

        mockMvc.perform(post("/api/books")
                        .with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(book)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Clean Code"));
    }

    @Test
    void create_shouldReturn400_whenTitleIsBlank() throws Exception {
        Book invalidBook = Book.builder()
                .title("")
                .author("Robert C. Martin")
                .isbn("978-0132350884")
                .build();

        mockMvc.perform(post("/api/books")
                        .with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidBook)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").exists());
    }

    @Test
    void findById_shouldReturnBook_whenBookExists() throws Exception {
        when(bookService.findById(1L)).thenReturn(book);

        mockMvc.perform(get("/api/books/{id}", 1L).with(jwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.author").value("Robert C. Martin"));
    }

    @Test
    void findById_shouldReturn404_whenBookDoesNotExist() throws Exception {
        when(bookService.findById(eq(99L)))
                .thenThrow(new BookNotFoundException(99L));

        mockMvc.perform(get("/api/books/{id}", 99L).with(jwt()))
                .andExpect(status().isNotFound())
                .andExpect(content().string("Book not found with id: 99"));
    }

    @Test
    void update_shouldReturn200_whenBookIsValid() throws Exception {
        Book updatedBook = Book.builder()
                .id(1L)
                .title("Clean Architecture")
                .author("Robert C. Martin")
                .isbn("978-0134494166")
                .build();

        when(bookService.update(eq(1L), any(Book.class))).thenReturn(updatedBook);

        mockMvc.perform(put("/api/books/{id}", 1L)
                        .with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updatedBook)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Clean Architecture"))
                .andExpect(jsonPath("$.isbn").value("978-0134494166"));
    }

    @Test
    void update_shouldReturn400_whenTitleIsBlank() throws Exception {
        Book invalidBook = Book.builder()
                .title("")
                .author("Robert C. Martin")
                .isbn("978-0132350884")
                .build();

        mockMvc.perform(put("/api/books/{id}", 1L)
                        .with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidBook)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").exists());
    }

    @Test
    void update_shouldReturn404_whenBookDoesNotExist() throws Exception {
        when(bookService.update(eq(99L), any(Book.class)))
                .thenThrow(new BookNotFoundException(99L));

        mockMvc.perform(put("/api/books/{id}", 99L)
                        .with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(book)))
                .andExpect(status().isNotFound())
                .andExpect(content().string("Book not found with id: 99"));
    }

    @Test
    void delete_shouldReturn204_whenBookExists() throws Exception {
        doNothing().when(bookService).delete(1L);

        mockMvc.perform(delete("/api/books/{id}", 1L).with(jwt()))
                .andExpect(status().isNoContent());

        verify(bookService, times(1)).delete(1L);
    }

    @Test
    void delete_shouldReturn404_whenBookDoesNotExist() throws Exception {
        doThrow(new BookNotFoundException(99L)).when(bookService).delete(99L);

        mockMvc.perform(delete("/api/books/{id}", 99L).with(jwt()))
                .andExpect(status().isNotFound())
                .andExpect(content().string("Book not found with id: 99"));
    }

    @Test
    void delete_shouldReturn401_whenNotAuthenticated() throws Exception {
        mockMvc.perform(delete("/api/books/{id}", 1L))
                .andExpect(status().isUnauthorized());

        verify(bookService, never()).delete(any());
    }
}
