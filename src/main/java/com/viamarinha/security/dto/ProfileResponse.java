package com.viamarinha.security.dto;

/**
 * Réponse de GET /api/profile.
 *
 * Remplace le Map.of(...) d'origine, qui levait une NullPointerException — donc un 500 —
 * dès qu'un claim manquait, Map.of refusant les valeurs nulles. Tous les champs sont ici
 * nullables par construction : un token parfaitement valide peut ne porter ni email ni
 * scope, et l'API doit alors répondre en mode dégradé, pas échouer.
 *
 * Le type explicite sert aussi de contrat : un Map&lt;String, Object&gt; se traduirait en
 * TypeScript par un { [key: string]: any } inexploitable côté client généré.
 */
public record ProfileResponse(
        String subject,
        String issuer,
        String username,
        String email,
        String scope
) {
}
