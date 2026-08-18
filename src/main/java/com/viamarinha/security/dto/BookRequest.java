package com.viamarinha.security.dto;

import jakarta.validation.constraints.NotBlank;

// Pas de champ id : un client ne peut jamais en injecter un, que ce soit en création
// (évite l'écrasement d'un livre existant via JpaRepository.save()) ou en update
// (l'id vient uniquement du path variable).
public record BookRequest(
        @NotBlank(message = "Le titre est obligatoire") String title,
        @NotBlank(message = "L'auteur est obligatoire") String author,
        @NotBlank(message = "L'ISBN est obligatoire") String isbn
) {
}
