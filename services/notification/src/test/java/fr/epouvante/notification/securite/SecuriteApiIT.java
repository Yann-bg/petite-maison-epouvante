package fr.epouvante.notification.securite;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import fr.epouvante.notification.support.ClientApi;
import fr.epouvante.notification.support.IntegrationBase;
import fr.epouvante.notification.support.JetonsSignes;

/**
 * Vérification des jetons par la configuration réelle du service (ENF-01) : chaque défaut du jeton est
 * refusé (401), un jeton valide sans le rôle requis est interdit (403). Un jeton émis pour le service troc
 * (audience {@code troc}) n'ouvre pas les notifications : un jeton volé sur un service ne sert pas sur l'autre.
 */
class SecuriteApiIT extends IntegrationBase {

    private static final String CHEMIN = "/api/notifications";

    private ClientApi api;

    @BeforeEach
    void preparer() {
        api = new ClientApi(port);
    }

    static Stream<Arguments> jetonsRefuses() {
        return Stream.of(
            Arguments.of("expiré", JetonsSignes.jeton().roles("MEMBRE").validite(Duration.ofMinutes(-5)).creer()),
            Arguments.of("signé par une autre clé", JetonsSignes.jeton().roles("MEMBRE").signeParUneAutreCle().creer()),
            Arguments.of("émis pour le service troc", JetonsSignes.jeton().roles("MEMBRE").audience("troc").creer()),
            Arguments.of("émis par un autre serveur", JetonsSignes.jeton().roles("MEMBRE").emetteur("https://pirate.test").creer()),
            Arguments.of("illisible", "pas.un.jeton"));
    }

    @ParameterizedTest(name = "jeton {0} : 401")
    @MethodSource("jetonsRefuses")
    void unJetonInvalideEstRefuse(String cas, String jeton) {
        ResponseEntity<String> reponse = api.get(CHEMIN, jeton);

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(reponse.getHeaders().getFirst("WWW-Authenticate")).startsWith("Bearer");
    }

    @Test
    void sansJetonUneEcritureEstRefuseeAvec401() {
        assertThat(api.put("/api/notifications/centres-interet", "{\"categories\":[]}", null).getStatusCode())
            .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void unJetonSansLeRoleMembreEstInterdit() {
        assertThat(api.get(CHEMIN, JetonsSignes.jeton().roles("AUTRE").creer()).getStatusCode())
            .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void uneRouteNonPrevueEstRefuseeParDefaut() {
        assertThat(api.get("/api/administration", JetonsSignes.membre("alice")).getStatusCode())
            .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void lesReponsesPortentLesEnTetesDeSecurite() {
        ResponseEntity<String> reponse = api.get(CHEMIN, JetonsSignes.membre("alice"));

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reponse.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(reponse.getHeaders().getFirst("X-Frame-Options")).isEqualTo("DENY");
        assertThat(reponse.getHeaders().getFirst("Cache-Control")).contains("no-store");
    }
}
