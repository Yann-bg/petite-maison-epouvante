package fr.epouvante.troc.annonce;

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

import fr.epouvante.troc.support.Annonces;
import fr.epouvante.troc.support.ClientApi;
import fr.epouvante.troc.support.IntegrationBase;
import fr.epouvante.troc.support.JetonsSignes;

/**
 * Vérification des jetons par la configuration réelle du service (ENF-01) : chaque défaut du jeton
 * est refusé (401), un jeton valide sans le rôle requis est interdit (403).
 */
class SecuriteApiIT extends IntegrationBase {

    private ClientApi api;

    @BeforeEach
    void preparer() {
        api = new ClientApi(port);
    }

    static Stream<Arguments> jetonsRefuses() {
        return Stream.of(
            Arguments.of("expiré", JetonsSignes.jeton().roles("MEMBRE").validite(Duration.ofMinutes(-5)).creer()),
            Arguments.of("signé par une autre clé", JetonsSignes.jeton().roles("MEMBRE").signeParUneAutreCle().creer()),
            Arguments.of("émis pour un autre service", JetonsSignes.jeton().roles("MEMBRE").audience("notification").creer()),
            Arguments.of("émis par un autre serveur", JetonsSignes.jeton().roles("MEMBRE").emetteur("https://pirate.test").creer()),
            Arguments.of("illisible", "pas.un.jeton"));
    }

    @ParameterizedTest(name = "jeton {0} : 401")
    @MethodSource("jetonsRefuses")
    void unJetonInvalideEstRefuse(String cas, String jeton) {
        ResponseEntity<String> reponse = api.post("/api/troc/annonces", Annonces.conforme("FIGURINES"), jeton);

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(reponse.getHeaders().getFirst("WWW-Authenticate")).startsWith("Bearer");
    }

    @Test
    void unJetonSansLeRoleMembreEstInterdit() {
        ResponseEntity<String> reponse = api.post("/api/troc/annonces", Annonces.conforme("FIGURINES"),
            JetonsSignes.jeton().roles("AUTRE").creer());

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void uneRouteNonPrevueEstRefuseeParDefaut() {
        assertThat(api.post("/api/troc/annonces/administration", "{}", JetonsSignes.membre("chloe")).getStatusCode())
            .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void lesReponsesPortentLesEnTetesDeSecurite() {
        ResponseEntity<String> reponse = api.get("/api/troc/annonces");

        assertThat(reponse.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(reponse.getHeaders().getFirst("X-Frame-Options")).isEqualTo("DENY");
        assertThat(reponse.getHeaders().getFirst("Cache-Control")).contains("no-store");
    }
}
