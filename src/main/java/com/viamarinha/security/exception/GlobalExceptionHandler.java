package com.viamarinha.security.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Toutes les erreurs sortent au format ProblemDetail (RFC 7807), servi en
 * application/problem+json. Avant, l'API renvoyait trois formes distinctes selon le cas
 * (String pour 404 et 409, Map pour 400) : un client typé aurait dû modeliser les trois.
 *
 * Volontairement PAS d'extends ResponseEntityExceptionHandler : cette classe de base
 * reprendrait la main sur MethodArgumentNotValidException et sur une vingtaine d'autres
 * exceptions Spring, ce qui changerait plus de comportements que ce chantier n'en vise.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BookNotFoundException.class)
    public ProblemDetail handleBookNotFoundException(BookNotFoundException ex) {

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Livre introuvable");
        return problem;
    }

    @ExceptionHandler(DuplicateIsbnException.class)
    public ProblemDetail handleDuplicateIsbnException(DuplicateIsbnException ex) {

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("ISBN déjà utilisé");
        return problem;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidationException(MethodArgumentNotValidException ex) {

        // LinkedHashMap et non HashMap : l'ordre des champs suit celui du BindingResult,
        // donc la réponse est reproductible d'une exécution à l'autre.
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> errors.put(error.getField(), error.getDefaultMessage()));

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "La requête contient des champs invalides");
        problem.setTitle("Requête invalide");

        // ⚠️ Les erreurs sont nichées sous "errors" et non remontées à la racine : en RFC 7807
        // la clé "title" désigne le libellé de l'erreur. À la racine, l'erreur de validation du
        // champ title d'un livre l'écraserait — deux sens pour une même clé.
        problem.setProperty("errors", errors);
        return problem;
    }
}
