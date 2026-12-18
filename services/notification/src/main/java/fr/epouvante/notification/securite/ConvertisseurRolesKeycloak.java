package fr.epouvante.notification.securite;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Keycloak place les rôles du realm dans {@code realm_access.roles} ; Spring Security attend des autorités
 * préfixées {@code ROLE_}. {@code MEMBRE} devient {@code ROLE_MEMBRE}, utilisable par {@code hasRole("MEMBRE")}.
 *
 * <p>Un claim absent ou mal formé ne donne aucun rôle : l'accès est refusé par défaut.
 */
public class ConvertisseurRolesKeycloak implements Converter<Jwt, Collection<GrantedAuthority>> {

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        if (!(jwt.getClaims().get("realm_access") instanceof Map<?, ?> realmAccess)
            || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream()
            .filter(String.class::isInstance)
            .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role))
            .toList();
    }
}
