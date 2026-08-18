package com.viamarinha.security.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

// Convertisseur sans dependance ni etat : on l'instancie directement, pas de contexte Spring.
class KeycloakRealmRoleConverterTest {

    private final KeycloakRealmRoleConverter converter = new KeycloakRealmRoleConverter();

    private Jwt jwtWith(Map<String, Object> claims) {
        Jwt.Builder builder = Jwt.withTokenValue("token").header("alg", "none");
        claims.forEach(builder::claim);
        return builder.build();
    }

    private List<String> authoritiesOf(Jwt jwt) {
        return converter.convert(jwt).stream()
                .map(GrantedAuthority::getAuthority)
                .toList();
    }

    @Test
    void convert_shouldPrefixRealmRolesWithRole() {
        Jwt jwt = jwtWith(Map.of(
                "realm_access", Map.of("roles", List.of("ADMIN", "USER"))
        ));

        assertThat(authoritiesOf(jwt)).containsExactlyInAnyOrder("ROLE_ADMIN", "ROLE_USER");
    }

    @Test
    void convert_shouldKeepScopeAuthorities() {
        Jwt jwt = jwtWith(Map.of(
                "scope", "read write",
                "realm_access", Map.of("roles", List.of("USER"))
        ));

        // Les SCOPE_* du convertisseur par defaut ne doivent pas etre perdus.
        assertThat(authoritiesOf(jwt))
                .containsExactlyInAnyOrder("SCOPE_read", "SCOPE_write", "ROLE_USER");
    }

    @Test
    void convert_shouldReturnOnlyScopes_whenRealmAccessIsAbsent() {
        Jwt jwt = jwtWith(Map.of("scope", "read"));

        assertThat(authoritiesOf(jwt)).containsExactly("SCOPE_read");
    }

    @Test
    void convert_shouldNotFail_whenRolesIsNotACollection() {
        // realm_access reste du JSON arbitraire : un claim malforme ne doit pas
        // faire echouer l'authentification, juste ne produire aucun role.
        Jwt jwt = jwtWith(Map.of(
                "scope", "read",
                "realm_access", Map.of("roles", "ADMIN")
        ));

        assertThat(authoritiesOf(jwt)).containsExactly("SCOPE_read");
    }

    @Test
    void convert_shouldReturnEmpty_whenNoScopeAndNoRoles() {
        Jwt jwt = jwtWith(Map.of("sub", "abc"));

        assertThat(authoritiesOf(jwt)).isEmpty();
    }
}
