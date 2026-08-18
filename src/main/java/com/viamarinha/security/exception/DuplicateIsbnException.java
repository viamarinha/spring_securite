package com.viamarinha.security.exception;

public class DuplicateIsbnException extends RuntimeException {

    // On conserve la cause (DataIntegrityViolationException) : le detail SQL reste
    // dans les logs alors que le client ne recoit que le message metier.
    public DuplicateIsbnException(String isbn, Throwable cause) {
        super("Un livre existe déjà avec l'ISBN : " + isbn, cause);
    }
}
