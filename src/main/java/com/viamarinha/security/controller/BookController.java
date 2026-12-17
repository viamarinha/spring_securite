package com.viamarinha.security.controller;

import com.viamarinha.security.dto.BookRequest;
import com.viamarinha.security.dto.BookResponse;
import com.viamarinha.security.entity.Book;
import com.viamarinha.security.mapper.BookMapper;
import com.viamarinha.security.service.BookService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static com.viamarinha.security.config.OpenApiConfig.FORBIDDEN;
import static com.viamarinha.security.config.OpenApiConfig.UNAUTHORIZED;

/**
 * Les réponses documentées ici sont celles que l'API renvoie RÉELLEMENT, pas celles que
 * springdoc devine : sans annotation, il annonçait 200 partout, y compris pour la création
 * (201) et la suppression (204). Un client TypeScript généré depuis api/openapi.json aurait
 * hérité de ces codes faux.
 *
 * 401 et 403 sont déclarés au niveau de la classe : toutes les routes /api/books exigent au
 * moins le rôle USER (voir SecurityConfig), donc un token sans rôle est refusé partout.
 */
@ApiResponse(responseCode = "401", ref = UNAUTHORIZED)
@ApiResponse(responseCode = "403", ref = FORBIDDEN)
@RestController
@RequestMapping("/api/books")
@RequiredArgsConstructor
public class BookController {

    private final BookService service;
    private final BookMapper mapper;

    private static final String PROBLEM_JSON = "application/problem+json";

    @ApiResponse(responseCode = "200", description = "Tous les livres")
    @GetMapping
    public List<BookResponse> findAll() {
        return service.findAll().stream()
                .map(mapper::toResponse)
                .toList();
    }

    @ApiResponse(responseCode = "201", description = "Livre créé")
    @ApiResponse(responseCode = "400", description = "Champs invalides, détaillés sous errors",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "ISBN déjà utilisé",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping
    public ResponseEntity<BookResponse> create(@Valid @RequestBody BookRequest request) {
        Book createdBook = service.create(mapper.toEntity(request));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mapper.toResponse(createdBook));
    }

    @ApiResponse(responseCode = "200", description = "Le livre")
    @ApiResponse(responseCode = "404", description = "Aucun livre avec cet id",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    public ResponseEntity<BookResponse> findById(@PathVariable Long id) {
        return ResponseEntity.ok(mapper.toResponse(service.findById(id)));
    }

    @ApiResponse(responseCode = "200", description = "Livre modifié (rôle ADMIN)")
    @ApiResponse(responseCode = "400", description = "Champs invalides, détaillés sous errors",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "Aucun livre avec cet id",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "ISBN déjà utilisé par un autre livre",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PutMapping("/{id}")
    public ResponseEntity<BookResponse> update(@PathVariable Long id, @Valid @RequestBody BookRequest request) {
        Book updatedBook = service.update(id, mapper.toEntity(request));
        return ResponseEntity.ok(mapper.toResponse(updatedBook));
    }

    @ApiResponse(responseCode = "204", description = "Livre supprimé (rôle ADMIN)")
    @ApiResponse(responseCode = "404", description = "Aucun livre avec cet id",
            content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
