package com.viamarinha.security.service;

import com.viamarinha.security.entity.Book;
import com.viamarinha.security.exception.BookNotFoundException;
import com.viamarinha.security.exception.DuplicateIsbnException;
import com.viamarinha.security.repository.BookRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class BookServiceImpl implements BookService {

    private final BookRepository repository;

    @Override
    public List<Book> findAll() {
        return repository.findAll();
    }

    @Override
    public Book create(Book book) {
        // L'id etant genere en IDENTITY, Hibernate execute l'INSERT des save() et non
        // au commit : la violation de contrainte remonte donc bien dans ce try.
        try {
            return repository.save(book);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateIsbnException(book.getIsbn(), ex);
        }
    }

    @Override
    public Book findById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new BookNotFoundException(id));
    }

    @Override
    public Book update(Long id, Book book) {
        Book existingBook = repository.findById(id)
                .orElseThrow(() -> new BookNotFoundException(id));

        existingBook.setTitle(book.getTitle());
        existingBook.setAuthor(book.getAuthor());
        existingBook.setIsbn(book.getIsbn());

        try {
            return repository.save(existingBook);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateIsbnException(book.getIsbn(), ex);
        }
    }

    @Override
    public void delete(Long id) {
        if (!repository.existsById(id)) {
            throw new BookNotFoundException(id);
        }
        repository.deleteById(id);
    }
}
