package com.viamarinha.security.support;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Forge des JWT réellement signés en RS256, portant les claims d'un token Keycloak
 * ({@code realm_access}, {@code scope}, {@code preferred_username}...), sans passer par
 * un {@code JwtDecoder} mocké.
 *
 * <p>Décision 1 de docs/plan-testcontainers.md : un vrai token capturé expire, et un
 * {@code JwtDecoder} mocké court-circuite précisément la validation qu'on veut couvrir.
 * Signer avec une vraie clé RSA dont la partie publique est publiée par
 * {@link LocalJwksServer} fait dérouler la chaîne complète — validation de signature,
 * de {@code iss}, d'expiration, puis {@code KeycloakRealmRoleConverter} — comme en
 * production. Bonus : cela permet de forger des cas qu'un vrai Keycloak refuserait de
 * produire (token expiré, {@code realm_access} malformé, signature d'une autre clé).
 */
public final class JwtForger {

    private final RSAKey signingKey;
    private final String issuer;

    public JwtForger(RSAKey signingKey, String issuer) {
        this.signingKey = signingKey;
        this.issuer = issuer;
    }

    /**
     * Génère une paire RSA à usage unique. Disposer de deux clés distinctes permet de
     * forger un token signé par une clé <b>absente</b> du JWKS publié, et donc de vérifier
     * que la signature est réellement validée (401) au lieu d'être crue sur parole.
     */
    public static RSAKey generateSigningKey() {
        try {
            return new RSAKeyGenerator(2048)
                    .keyID(UUID.randomUUID().toString())
                    .generate();
        } catch (JOSEException e) {
            throw new IllegalStateException("Échec de génération de la clé RSA de test", e);
        }
    }

    /** Token valide portant les rôles realm demandés, comme Keycloak les émet. */
    public String tokenWithRoles(String... roles) {
        return sign(baseClaims()
                .claim("realm_access", Map.of("roles", List.of(roles)))
                .build());
    }

    /**
     * Token valide mais sans claim {@code realm_access} : l'utilisateur est authentifié
     * (pas de 401) sans porter aucun rôle (403 sur les routes protégées par hasRole).
     */
    public String tokenWithoutRoles() {
        return sign(baseClaims().build());
    }

    /** {@code realm_access.roles} n'est pas une collection : le claim reste du JSON arbitraire. */
    public String tokenWithMalformedRoles() {
        return sign(baseClaims()
                .claim("realm_access", Map.of("roles", "USER"))
                .build());
    }

    /** Signature valide, mais token expiré depuis une heure. */
    public String expiredToken(String... roles) {
        Instant past = Instant.now().minusSeconds(3600);
        return sign(baseClaims()
                .issueTime(Date.from(past.minusSeconds(300)))
                .expirationTime(Date.from(past))
                .claim("realm_access", Map.of("roles", List.of(roles)))
                .build());
    }

    private JWTClaimsSet.Builder baseClaims() {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject(UUID.randomUUID().toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(300)))
                .claim("azp", "spring-api-client")
                .claim("scope", "profile email")
                .claim("preferred_username", "andriy")
                .claim("email", "andriy@test.com");
    }

    private String sign(JWTClaimsSet claimsSet) {
        try {
            JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                    .type(JOSEObjectType.JWT)
                    .keyID(signingKey.getKeyID())
                    .build();
            SignedJWT signedJWT = new SignedJWT(header, claimsSet);
            signedJWT.sign(new RSASSASigner(signingKey));
            return signedJWT.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException("Échec de signature du JWT de test", e);
        }
    }
}
