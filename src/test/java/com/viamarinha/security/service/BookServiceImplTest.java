package com.viamarinha.security.service;

import com.viamarinha.security.entity.Book;
import com.viamarinha.security.exception.BookNotFoundException;
import com.viamarinha.security.repository.BookRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
// Le projet fixe junit.jupiter.testinstance.lifecycle.default=per_class globalement,
// ce qui casse l'isolation des mocks Mockito entre méthodes de test : on force per_method ici.
@TestInstance(TestInstance.Lifecycle.PER_METHOD)
class BookServiceImplTest {

    @Mock
    private BookRepository repository;

    @InjectMocks
    private BookServiceImpl service;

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
    void findAll_shouldReturnAllBooks() {
        when(repository.findAll()).thenReturn(List.of(book));

        List<Book> result = service.findAll();

        assertThat(result).hasSize(1).containsExactly(book);
        verify(repository, times(1)).findAll();
    }

    @Test
    void findAll_shouldReturnEmptyList_whenNoBooks() {
        when(repository.findAll()).thenReturn(List.of());

        List<Book> result = service.findAll();

        assertThat(result).isEmpty();
    }

    @Test
    void create_shouldSaveAndReturnBook() {
        when(repository.save(book)).thenReturn(book);

        Book result = service.create(book);

        assertThat(result).isEqualTo(book);
        verify(repository, times(1)).save(book);
    }

    @Test
    void findById_shouldReturnBook_whenBookExists() {
        when(repository.findById(1L)).thenReturn(Optional.of(book));

        Book result = service.findById(1L);

        assertThat(result).isEqualTo(book);
    }

    @Test
    void findById_shouldThrowBookNotFoundException_whenBookDoesNotExist() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findById(99L))
                .isInstanceOf(BookNotFoundException.class)
                .hasMessage("Book not found with id: 99");

        verify(repository, never()).save(any());
    }
}
