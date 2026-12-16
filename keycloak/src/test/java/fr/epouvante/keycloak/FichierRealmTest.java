package fr.epouvante.keycloak;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Garde-fous sur le fichier versionné, vérifiés en quelques millisecondes et sans Docker.
 *
 * <p>Ils visent surtout l'erreur classique : remplacer ce fichier par un export complet de la console
 * d'administration. Un tel export contient les <b>clés privées de signature</b> du realm (composants
 * {@code rsa-generated}), et éventuellement des comptes avec l'empreinte de leur mot de passe.
 */
@DisplayName("Fichier du realm epouvante")
class FichierRealmTest {

    private static final JsonNode REALM = JsonMapper.builder().build()
        .readTree(Path.of("realm", "epouvante-realm.json").toFile());

    private static List<JsonNode> clients() {
        List<JsonNode> clients = new ArrayList<>();
        REALM.get("clients").forEach(clients::add);
        return clients;
    }

    private static JsonNode client(String clientId) {
        return clients().stream().filter(c -> clientId.equals(c.get("clientId").asString())).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("ne contient ni clé, ni compte, ni secret : Keycloak génère les clés au premier démarrage")
    void neContientAucunSecret() {
        assertThat(REALM.propertyNames())
            .doesNotContain("users", "federatedUsers", "smtpServer", "identityProviders");
        assertThat(REALM.path("components").propertyNames())
            .as("seul le profil utilisateur est déclaré ; les fournisseurs de clés sont générés par Keycloak")
            .containsOnly("org.keycloak.userprofile.UserProfileProvider");
        assertThat(REALM.toString()).doesNotContain("privateKey", "\"secret\"", "hashedSaltedValue");
    }

    @Test
    @DisplayName("tous les clients sont publics : aucun secret client à protéger dans le dépôt")
    void clientsPublics() {
        assertThat(clients()).allSatisfy(c -> assertThat(c.get("publicClient").asBoolean()).isTrue());
    }

    @Test
    @DisplayName("aucune adresse de retour à joker : chaque redirection est déclarée exactement")
    void redirectionsExactes() {
        assertThat(clients()).allSatisfy(c -> c.path("redirectUris")
            .forEach(uri -> assertThat(uri.asString()).doesNotContain("*")));
    }

    @Test
    @DisplayName("le client de l'interface n'autorise que Authorization Code avec PKCE S256")
    void clientFrontend() {
        JsonNode frontend = client("epouvante-frontend");

        assertThat(frontend.at("/attributes/pkce.code.challenge.method").asString()).isEqualTo("S256");
        assertThat(frontend.get("standardFlowEnabled").asBoolean()).isTrue();
        assertThat(frontend.get("implicitFlowEnabled").asBoolean()).isFalse();
        assertThat(frontend.get("directAccessGrantsEnabled").asBoolean()).isFalse();
        assertThat(frontend.get("serviceAccountsEnabled").asBoolean()).isFalse();
        assertThat(frontend.get("fullScopeAllowed").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("HTTPS exigé hors du poste local")
    void httpsExige() {
        assertThat(REALM.get("sslRequired").asString()).isIn("external", "all");
    }
}
