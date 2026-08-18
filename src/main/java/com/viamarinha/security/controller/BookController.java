package com.viamarinha.security.controller;

import com.viamarinha.security.dto.BookRequest;
import com.viamarinha.security.dto.BookResponse;
import com.viamarinha.security.entity.Book;
import com.viamarinha.security.mapper.BookMapper;
import com.viamarinha.security.service.BookService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/books")
@RequiredArgsConstructor
public class BookController {

    private final BookService service;
    private final BookMapper mapper;

    @GetMapping
    public List<BookResponse> findAll() {
        return service.findAll().stream()
                .map(mapper::toResponse)
                .toList();
    }

    @PostMapping
    public ResponseEntity<BookResponse> create(@Valid @RequestBody BookRequest request) {
        Book createdBook = service.create(mapper.toEntity(request));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mapper.toResponse(createdBook));
    }

    @GetMapping("/{id}")
    public ResponseEntity<BookResponse> findById(@PathVariable Long id) {
        return ResponseEntity.ok(mapper.toResponse(service.findById(id)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<BookResponse> update(@PathVariable Long id, @Valid @RequestBody BookRequest request) {
        Book updatedBook = service.update(id, mapper.toEntity(request));
        return ResponseEntity.ok(mapper.toResponse(updatedBook));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
