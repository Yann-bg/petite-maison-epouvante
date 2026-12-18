package fr.epouvante.keycloak;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.startupcheck.OneShotStartupCheckStrategy;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import fr.epouvante.keycloak.support.ServeurKeycloak;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Import idempotent du realm en cluster (k8s/app/base/keycloak) : à chaque synchronisation Argo CD, un Job
 * keycloak-config-cli réapplique {@code realm/epouvante-realm.json} sur un Keycloak qui tourne déjà.
 *
 * <p>Contrairement à {@code --import-realm}, qui ignore un realm existant, le fichier reste ainsi la seule source :
 * une modification faite à la console est annulée à la synchronisation suivante. Le test lance la même image et
 * les mêmes réglages que le Job ({@code config-cli.properties}), contre un Keycloak qui n'a rien importé au démarrage.
 */
@DisplayName("Import idempotent du realm (keycloak-config-cli)")
class ImportIdempotentIT {

    private static final String ADMIN = "admin-import";
    private static final String MOT_DE_PASSE_ADMIN = ServeurKeycloak.motDePasseAleatoire();
    private static final Path FICHIER_REALM = Path.of("realm", "epouvante-realm.json");
    private static final Path REGLAGES = Path.of("config-cli.properties");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final Network RESEAU = Network.newNetwork();

    private static final GenericContainer<?> KEYCLOAK = new GenericContainer<>(
            DockerImageName.parse("quay.io/keycloak/keycloak:26.8.3"))
        .withNetwork(RESEAU)
        .withNetworkAliases("keycloak")
        .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", ADMIN)
        .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", MOT_DE_PASSE_ADMIN)
        .withEnv("KC_HEALTH_ENABLED", "true")
        .withCommand("start-dev") // aucun import au démarrage : seul keycloak-config-cli crée le realm
        .withExposedPorts(8080, 9000)
        .waitingFor(Wait.forHttp("/health/ready").forPort(9000).withStartupTimeout(Duration.ofMinutes(3)));

    @BeforeAll
    static void demarrerEtImporter() {
        KEYCLOAK.start();
        appliquerLeFichier();
    }

    @AfterAll
    static void arreter() {
        KEYCLOAK.stop();
        RESEAU.close();
    }

    @Test
    @DisplayName("crée le realm absent : chaque réglage du fichier est en place")
    void creeLeRealm() {
        verifierLesReglagesDuFichier();
        assertThat(client("epouvante-frontend").at("/attributes/pkce.code.challenge.method").asString())
            .isEqualTo("S256");
    }

    @Test
    @DisplayName("annule une modification faite à la console : le fichier reste la seule source")
    void corrigeUneDerive() {
        ObjectNode realm = (ObjectNode) admin("GET", "", null).body();
        realm.put("accessTokenLifespan", 3600);
        realm.put("bruteForceProtected", false);
        realm.put("passwordPolicy", "length(4)");
        assertThat(admin("PUT", "", realm).statusCode()).isEqualTo(204);
        ObjectNode frontend = (ObjectNode) client("epouvante-frontend");
        frontend.putArray("redirectUris").add("https://pirate.example/*");
        assertThat(admin("PUT", "/clients/" + frontend.get("id").asString(), frontend).statusCode()).isEqualTo(204);

        appliquerLeFichier();

        verifierLesReglagesDuFichier();
        assertThat(client("epouvante-frontend").get("redirectUris").toString()).doesNotContain("pirate");
    }

    @Test
    @DisplayName("conserve les comptes et les clés de signature : les sessions et jetons en cours restent valides")
    void conserveComptesEtCles() {
        String identifiant = "membre-" + UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> compte = Map.of("username", identifiant, "email", identifiant + "@exemple.test",
            "enabled", true);
        assertThat(admin("POST", "/users", compte).statusCode()).isEqualTo(201);
        String clesAvant = cles();

        appliquerLeFichier();

        assertThat(admin("GET", "/users?exact=true&username=" + identifiant, null).body()).hasSize(1);
        assertThat(cles()).isEqualTo(clesAvant);
    }

    @Test
    @DisplayName("une nouvelle application sans changement du fichier ne modifie rien")
    void reapplicationSansEffet() {
        appliquerLeFichier();
        JsonNode realmAvant = admin("GET", "", null).body();
        JsonNode clientsAvant = admin("GET", "/clients", null).body();

        appliquerLeFichier();

        assertThat(admin("GET", "", null).body()).isEqualTo(realmAvant);
        assertThat(admin("GET", "/clients", null).body()).isEqualTo(clientsAvant);
    }

    // --- keycloak-config-cli ----------------------------------------------------------------------------

    /** Même image et mêmes réglages que le Job Kubernetes ; échoue si l'outil se termine en erreur. */
    private static void appliquerLeFichier() {
        try (GenericContainer<?> outil = new GenericContainer<>(
                DockerImageName.parse("adorsys/keycloak-config-cli:6.6.0-26.8.1"))) {
            outil.withNetwork(RESEAU)
                .withEnv(reglages())
                .withEnv("KEYCLOAK_URL", "http://keycloak:8080")
                .withEnv("KEYCLOAK_USER", ADMIN)
                .withEnv("KEYCLOAK_PASSWORD", MOT_DE_PASSE_ADMIN)
                .withCopyFileToContainer(MountableFile.forHostPath(FICHIER_REALM), "/config/epouvante-realm.json")
                .withStartupCheckStrategy(new OneShotStartupCheckStrategy().withTimeout(Duration.ofMinutes(3)))
                .start();
        }
    }

    /** @return les variables de {@code config-cli.properties}, lues comme Kustomize les lit pour la ConfigMap du Job */
    private static Map<String, String> reglages() {
        try {
            Map<String, String> variables = new LinkedHashMap<>();
            for (String ligne : Files.readAllLines(REGLAGES)) {
                String texte = ligne.strip();
                if (!texte.isEmpty() && !texte.startsWith("#")) {
                    int egal = texte.indexOf('=');
                    variables.put(texte.substring(0, egal), texte.substring(egal + 1));
                }
            }
            return variables;
        } catch (IOException e) {
            throw new IllegalStateException("Réglages de keycloak-config-cli illisibles", e);
        }
    }

    // --- Vérifications ----------------------------------------------------------------------------------

    /** Chaque réglage simple (texte, nombre, booléen) du fichier a la même valeur dans le realm en service. */
    private static void verifierLesReglagesDuFichier() {
        JsonNode attendu = JSON.readTree(FICHIER_REALM.toFile());
        JsonNode reel = admin("GET", "", null).body();
        attendu.properties().stream()
            .filter(champ -> champ.getValue().isValueNode())
            .forEach(champ -> assertThat(reel.get(champ.getKey()))
                .as("réglage %s du realm", champ.getKey())
                .isEqualTo(champ.getValue()));
    }

    private static JsonNode client(String clientId) {
        return admin("GET", "/clients?clientId=" + clientId, null).body().get(0);
    }

    /** @return les identifiants des clés publiques du realm (JWKS) */
    private static String cles() {
        return get(adresse() + "/realms/epouvante/protocol/openid-connect/certs").findValuesAsString("kid").toString();
    }

    // --- HTTP -------------------------------------------------------------------------------------------

    private record Reponse(int statusCode, JsonNode body) {
    }

    private static String adresse() {
        return "http://" + KEYCLOAK.getHost() + ":" + KEYCLOAK.getMappedPort(8080);
    }

    private static Reponse admin(String methode, String chemin, Object corps) {
        HttpRequest.BodyPublisher contenu = corps == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(corps));
        HttpResponse<String> reponse = envoyer(HttpRequest.newBuilder(
                URI.create(adresse() + "/admin/realms/epouvante" + chemin))
            .header("Authorization", "Bearer " + jetonAdmin())
            .header("Content-Type", "application/json")
            .method(methode, contenu)
            .build());
        JsonNode corpsReponse = reponse.body().isEmpty() ? JSON.nullNode() : JSON.readTree(reponse.body());
        return new Reponse(reponse.statusCode(), corpsReponse);
    }

    private static String jetonAdmin() {
        HttpResponse<String> reponse = envoyer(ServeurKeycloak.formulaire(
            adresse() + "/realms/master/protocol/openid-connect/token", Map.of("grant_type", "password",
                "client_id", "admin-cli", "username", ADMIN, "password", MOT_DE_PASSE_ADMIN)));
        return JSON.readTree(reponse.body()).get("access_token").asString();
    }

    private static JsonNode get(String adresse) {
        return JSON.readTree(envoyer(HttpRequest.newBuilder(URI.create(adresse)).GET().build()).body());
    }

    private static HttpResponse<String> envoyer(HttpRequest requete) {
        try {
            return HTTP.send(requete, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalStateException("Keycloak injoignable", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Appel à Keycloak interrompu", e);
        }
    }
}
