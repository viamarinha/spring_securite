package com.viamarinha.security.mapper;

import com.viamarinha.security.dto.BookRequest;
import com.viamarinha.security.dto.BookResponse;
import com.viamarinha.security.entity.Book;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// Pas de mock ici : le mapping est une logique pure et déterministe, on utilise donc
// directement l'implémentation générée par MapStruct (BookMapperImpl), sans contexte
// Spring — cohérent avec le style des autres tests unitaires du projet.
class BookMapperTest {

    private final BookMapper mapper = new BookMapperImpl();

    private BookRequest request;

    @BeforeEach
    void setUp() {
        request = new BookRequest("Clean Code", "Robert C. Martin", "978-0132350884");
    }

    @Test
    void toEntity_shouldMapFieldsAndIgnoreId() {
        Book book = mapper.toEntity(request);

        assertThat(book.getId()).isNull();
        assertThat(book.getTitle()).isEqualTo("Clean Code");
        assertThat(book.getAuthor()).isEqualTo("Robert C. Martin");
        assertThat(book.getIsbn()).isEqualTo("978-0132350884");
    }

    @Test
    void toResponse_shouldMapAllFieldsIncludingId() {
        Book book = Book.builder()
                .id(1L)
                .title("Clean Code")
                .author("Robert C. Martin")
                .isbn("978-0132350884")
                .build();

        BookResponse response = mapper.toResponse(book);

        assertThat(response).isEqualTo(new BookResponse(1L, "Clean Code", "Robert C. Martin", "978-0132350884"));
    }
}
