package com.viamarinha.security.repository;

import com.viamarinha.security.entity.Book;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BookRepository extends JpaRepository<Book, Long> {
}
