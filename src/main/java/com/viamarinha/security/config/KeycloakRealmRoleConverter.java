package com.viamarinha.security.config;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;

/**
 * Ajoute les rôles Keycloak (claim realm_access.roles) aux authorities Spring Security.
 *
 * <p>Par défaut, Spring n'exploite que le claim {@code scope} et produit des authorities
 * {@code SCOPE_*}. Les rôles du realm sont donc totalement ignorés, ce qui fait échouer
 * tout {@code hasRole(...)}. Ce convertisseur conserve les {@code SCOPE_*} existants et
 * y ajoute un {@code ROLE_<nom>} par rôle du realm.
 *
 * <p>Le préfixe {@code ROLE_} est obligatoire : {@code hasRole("ADMIN")} teste en réalité
 * la présence de l'authority {@code ROLE_ADMIN}.
 */
public class KeycloakRealmRoleConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private static final String REALM_ACCESS_CLAIM = "realm_access";
    private static final String ROLES_FIELD = "roles";
    private static final String ROLE_PREFIX = "ROLE_";

    private final JwtGrantedAuthoritiesConverter scopeConverter = new JwtGrantedAuthoritiesConverter();

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        Collection<GrantedAuthority> authorities = new ArrayList<>(scopeConverter.convert(jwt));

        Map<String, Object> realmAccess = jwt.getClaimAsMap(REALM_ACCESS_CLAIM);
        if (realmAccess == null) {
            return authorities;
        }

        // Un token de client (client_credentials) n'a pas forcement de realm_access.roles,
        // et le claim reste du JSON arbitraire : on ne suppose jamais le type.
        if (!(realmAccess.get(ROLES_FIELD) instanceof Collection<?> roles)) {
            return authorities;
        }

        roles.stream()
                .map(String::valueOf)
                .map(role -> new SimpleGrantedAuthority(ROLE_PREFIX + role))
                .forEach(authorities::add);

        return authorities;
    }
}
