package com.viamarinha.security.service;

import com.viamarinha.security.entity.Book;

import java.util.List;

public interface BookService {
    List<Book> findAll();

    Book create(Book book);

    Book findById(Long id);

    Book update(Long id, Book book);

    void delete(Long id);
}
