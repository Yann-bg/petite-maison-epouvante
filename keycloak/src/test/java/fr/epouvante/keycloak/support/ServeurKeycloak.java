package fr.epouvante.keycloak.support;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keycloak réel, démarré une fois pour toute la suite, qui importe le fichier versionné
 * {@code realm/epouvante-realm.json} exactement comme en développement ({@code start-dev --import-realm}).
 *
 * <p>Les comptes de test sont créés par l'API d'administration (realm master), avec des mots de passe tirés au
 * hasard à chaque exécution : aucun compte ni mot de passe n'est versionné.
 */
public final class ServeurKeycloak {

    public static final String REALM = "epouvante";
    public static final String CLIENT_FRONTEND = "epouvante-frontend";
    public static final String REDIRECTION = "http://localhost:4200/";

    private static final String ADMIN = "admin-tests";
    private static final String MOT_DE_PASSE_ADMIN = motDePasseAleatoire();
    private static final Path FICHIER_REALM = Path.of("realm", "epouvante-realm.json");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static final GenericContainer<?> CONTENEUR = demarrer();

    private ServeurKeycloak() {
    }

    private static GenericContainer<?> demarrer() {
        GenericContainer<?> conteneur = new GenericContainer<>(
                // Même version qu'en développement et en cluster (keycloak/README.md). Écrite en clair : la CI
                // pré-télécharge les images lues dans les DockerImageName.parse("…") (action images-testcontainers).
                DockerImageName.parse("quay.io/keycloak/keycloak:26.8.3"))
            .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", ADMIN)
            .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", MOT_DE_PASSE_ADMIN)
            .withEnv("KC_HEALTH_ENABLED", "true")
            .withCopyFileToContainer(MountableFile.forHostPath(FICHIER_REALM),
                "/opt/keycloak/data/import/epouvante-realm.json")
            .withCommand("start-dev", "--import-realm")
            .withExposedPorts(8080, 9000)
            .waitingFor(Wait.forHttp("/health/ready").forPort(9000).withStartupTimeout(Duration.ofMinutes(3)));
        conteneur.start();
        return conteneur;
    }

    /** @return un mot de passe conforme à la politique du realm (12 caractères au moins) */
    public static String motDePasseAleatoire() {
        return "mdp-" + UUID.randomUUID();
    }

    /** @return un identifiant de compte unique, pour que chaque test ait ses propres comptes */
    public static String identifiantAleatoire(String prefixe) {
        return prefixe + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    public static String adresseRealm() {
        return "http://" + CONTENEUR.getHost() + ":" + CONTENEUR.getMappedPort(8080) + "/realms/" + REALM;
    }

    public static String pointAutorisation() {
        return adresseRealm() + "/protocol/openid-connect/auth";
    }

    public static String pointJeton() {
        return adresseRealm() + "/protocol/openid-connect/token";
    }

    public static String pointJwks() {
        return adresseRealm() + "/protocol/openid-connect/certs";
    }

    // --- API d'administration ----------------------------------------------------------------------------

    /**
     * Crée un compte comme le ferait l'inscription : aucun rôle n'est attribué explicitement, il reçoit donc
     * les rôles par défaut du realm.
     *
     * @return l'identifiant Keycloak du compte ({@code sub} des jetons)
     */
    public static String creerCompte(String identifiant, String motDePasse) {
        Map<String, Object> compte = Map.of(
            "username", identifiant,
            "email", identifiant + "@exemple.test",
            "enabled", true,
            "credentials", List.of(Map.of("type", "password", "value", motDePasse, "temporary", false)));
        HttpResponse<String> reponse = admin("POST", "/users", compte);
        if (reponse.statusCode() != 201) {
            throw new IllegalStateException("Création du compte refusée : " + reponse.statusCode() + " " + reponse.body());
        }
        String emplacement = reponse.headers().firstValue("Location").orElseThrow();
        return emplacement.substring(emplacement.lastIndexOf('/') + 1);
    }

    public static void attribuerRole(String idCompte, String role) {
        modifierRole("POST", idCompte, role);
    }

    public static void retirerRole(String idCompte, String role) {
        modifierRole("DELETE", idCompte, role);
    }

    private static void modifierRole(String methode, String idCompte, String role) {
        JsonNode representation = JSON.readTree(admin("GET", "/roles/" + role, null).body());
        HttpResponse<String> reponse = admin(methode, "/users/" + idCompte + "/role-mappings/realm",
            List.of(JSON.convertValue(representation, Map.class)));
        if (reponse.statusCode() != 204) {
            throw new IllegalStateException("Modification du rôle " + role + " refusée : " + reponse.statusCode());
        }
    }

    /** @return la réponse de Keycloak : 204 si le mot de passe respecte la politique, 400 sinon */
    public static HttpResponse<String> changerMotDePasse(String idCompte, String motDePasse) {
        return admin("PUT", "/users/" + idCompte + "/reset-password",
            Map.of("type", "password", "value", motDePasse, "temporary", false));
    }

    /** @return l'état de la protection contre la force brute pour ce compte ({@code disabled}, {@code numFailures}) */
    public static JsonNode etatForceBrute(String idCompte) {
        return JSON.readTree(admin("GET", "/attack-detection/brute-force/users/" + idCompte, null).body());
    }

    private static HttpResponse<String> admin(String methode, String chemin, Object corps) {
        HttpRequest.BodyPublisher contenu = corps == null
            ? HttpRequest.BodyPublishers.noBody()
            : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(corps));
        HttpRequest requete = HttpRequest.newBuilder(URI.create(adresseAdmin() + chemin))
            .header("Authorization", "Bearer " + jetonAdmin())
            .header("Content-Type", "application/json")
            .method(methode, contenu)
            .build();
        return envoyer(requete);
    }

    private static String adresseAdmin() {
        return adresseRealm().replace("/realms/", "/admin/realms/");
    }

    private static String jetonAdmin() {
        String master = adresseRealm().replace("/realms/" + REALM, "/realms/master");
        HttpResponse<String> reponse = envoyer(formulaire(master + "/protocol/openid-connect/token", Map.of(
            "grant_type", "password", "client_id", "admin-cli", "username", ADMIN, "password", MOT_DE_PASSE_ADMIN)));
        return JSON.readTree(reponse.body()).get("access_token").asString();
    }

    // --- HTTP ----------------------------------------------------------------------------------------------

    public static HttpRequest formulaire(String adresse, Map<String, String> champs) {
        return HttpRequest.newBuilder(URI.create(adresse))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(encoder(champs)))
            .build();
    }

    public static String encoder(Map<String, String> champs) {
        return champs.entrySet().stream()
            .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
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
