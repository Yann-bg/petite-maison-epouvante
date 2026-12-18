package fr.epouvante.notification.securite;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** Les rôles du realm Keycloak (claim realm_access.roles) deviennent des rôles Spring Security. */
class ConvertisseurRolesKeycloakTest {

    private final ConvertisseurRolesKeycloak convertisseur = new ConvertisseurRolesKeycloak();

    private static Jwt jeton(Map<String, Object> claims) {
        Jwt.Builder constructeur = Jwt.withTokenValue("jeton").header("alg", "RS256").subject("membre-1")
            .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60));
        claims.forEach(constructeur::claim);
        return constructeur.build();
    }

    @Test
    void convertitLesRolesDuRealmEnRolesSpring() {
        var roles = convertisseur.convert(jeton(Map.of("realm_access", Map.of("roles", List.of("MEMBRE", "MODERATEUR")))));

        assertThat(roles).extracting(GrantedAuthority::getAuthority).containsExactlyInAnyOrder("ROLE_MEMBRE", "ROLE_MODERATEUR");
    }

    @Test
    void neDonneAucunRoleSansClaimRealmAccess() {
        assertThat(convertisseur.convert(jeton(Map.of("scope", "openid")))).isEmpty();
    }

    @Test
    void ignoreUnClaimRealmAccessMalForme() {
        assertThat(convertisseur.convert(jeton(Map.of("realm_access", Map.of("roles", "MEMBRE"))))).isEmpty();
        assertThat(convertisseur.convert(jeton(Map.of("realm_access", "MEMBRE")))).isEmpty();
    }

    @Test
    void ignoreLesValeursQuiNeSontPasDesChaines() {
        var roles = convertisseur.convert(jeton(Map.of("realm_access", Map.of("roles", List.of("MEMBRE", 42)))));

        assertThat(roles).extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_MEMBRE");
    }
}
