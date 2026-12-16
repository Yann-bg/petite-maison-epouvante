package fr.epouvante.keycloak.support;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Rejoue, en HTTP, ce que font le navigateur et l'interface Angular lors d'une connexion
 * <b>Authorization Code + PKCE</b> : demande d'autorisation, formulaire de connexion de Keycloak, redirection
 * porteuse du code, puis échange du code contre les jetons avec le vérificateur PKCE.
 *
 * <p>Une instance correspond à un navigateur (ses cookies) et à une tentative de connexion (son vérificateur).
 * Les cookies sont gérés ici plutôt que par {@code java.net.CookieManager}, qui écarte ceux d'un hôte sans point
 * comme {@code localhost} : Keycloak ne retrouverait pas la session de connexion.
 */
public final class NavigateurOidc {

    /** L'URL du formulaire est la seule cible {@code login-actions/authenticate} de la page de connexion. */
    private static final Pattern ACTION_FORMULAIRE = Pattern.compile("action=\"([^\"]*login-actions/authenticate[^\"]*)\"");
    private static final Pattern CODE = Pattern.compile("[?&]code=([^&#]+)");
    /** Message d'erreur affiché sous le champ identifiant (thème keycloak.v2, classe kc-feedback-text). */
    private static final Pattern MESSAGE_ERREUR = Pattern.compile("kc-feedback-text\"[^>]*>\\s*([^<]+?)\\s*<");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpClient http = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NEVER)
        .connectTimeout(Duration.ofSeconds(10))
        .build();
    private final String verificateur = Pkce.verificateur();
    private String derniereReponse = "";
    /** Un seul hôte (Keycloak) : le nom du cookie suffit comme clé. */
    private final Map<String, String> cookies = new LinkedHashMap<>();

    /** Jetons rendus par Keycloak à l'interface : accès (pour les API), identité, rafraîchissement. */
    public record Jetons(String acces, String identite, String rafraichissement) {
    }

    public String verificateur() {
        return verificateur;
    }

    /** Parcours complet d'un membre qui se connecte depuis l'interface. */
    public static Jetons connexion(String identifiant, String motDePasse) {
        NavigateurOidc navigateur = new NavigateurOidc();
        String code = navigateur.code(identifiant, motDePasse)
            .orElseThrow(() -> new IllegalStateException("Connexion refusée pour " + identifiant));
        return navigateur.jetons(navigateur.echanger(code, navigateur.verificateur()));
    }

    /** @return les paramètres d'une demande d'autorisation correcte : code, PKCE S256, redirection déclarée */
    public Map<String, String> demandeConforme() {
        Map<String, String> parametres = new HashMap<>();
        parametres.put("client_id", ServeurKeycloak.CLIENT_FRONTEND);
        parametres.put("response_type", "code");
        parametres.put("scope", "openid");
        parametres.put("redirect_uri", ServeurKeycloak.REDIRECTION);
        parametres.put("state", UUID.randomUUID().toString());
        parametres.put("code_challenge", Pkce.defi(verificateur));
        parametres.put("code_challenge_method", "S256");
        return parametres;
    }

    /** Envoie une demande d'autorisation, sans suivre la redirection. */
    public HttpResponse<String> autoriser(Map<String, String> parametres) {
        URI adresse = URI.create(ServeurKeycloak.pointAutorisation() + "?" + ServeurKeycloak.encoder(parametres));
        return envoyer(HttpRequest.newBuilder(adresse).GET().build());
    }

    /**
     * Demande d'autorisation conforme, puis saisie des identifiants dans le formulaire de Keycloak.
     *
     * @return le code d'autorisation, ou vide si Keycloak a réaffiché le formulaire (connexion refusée)
     */
    public Optional<String> code(String identifiant, String motDePasse) {
        HttpResponse<String> page = autoriser(demandeConforme());
        Matcher action = ACTION_FORMULAIRE.matcher(page.body());
        if (page.statusCode() != 200 || !action.find()) {
            throw new IllegalStateException("Formulaire de connexion attendu, reçu " + page.statusCode());
        }
        HttpResponse<String> reponse = envoyer(ServeurKeycloak.formulaire(action.group(1).replace("&amp;", "&"),
            Map.of("username", identifiant, "password", motDePasse)));
        if (reponse.statusCode() != 302) {
            derniereReponse = reponse.body();
            return Optional.empty();
        }
        Matcher code = CODE.matcher(reponse.headers().firstValue("Location").orElse(""));
        return code.find() ? Optional.of(code.group(1)) : Optional.empty();
    }

    /** @return le message affiché par Keycloak lors du dernier refus de connexion, vide s'il n'y en a pas */
    public String messageDuDernierRefus() {
        Matcher message = MESSAGE_ERREUR.matcher(derniereReponse);
        return message.find() ? message.group(1) : "";
    }

    /** Échange un code d'autorisation contre des jetons (étape réalisée par l'interface). */
    public HttpResponse<String> echanger(String code, String verificateurPresente) {
        return pointJeton(Map.of(
            "grant_type", "authorization_code",
            "client_id", ServeurKeycloak.CLIENT_FRONTEND,
            "code", code,
            "redirect_uri", ServeurKeycloak.REDIRECTION,
            "code_verifier", verificateurPresente));
    }

    /** Appel direct du point de jeton (rafraîchissement, ou tentative d'un flux interdit). */
    public HttpResponse<String> pointJeton(Map<String, String> champs) {
        return envoyer(ServeurKeycloak.formulaire(ServeurKeycloak.pointJeton(), champs));
    }

    public Jetons jetons(HttpResponse<String> reponse) {
        if (reponse.statusCode() != 200) {
            throw new IllegalStateException("Jetons refusés : " + reponse.statusCode() + " " + reponse.body());
        }
        JsonNode corps = JSON.readTree(reponse.body());
        return new Jetons(corps.get("access_token").asString(), corps.get("id_token").asString(),
            corps.get("refresh_token").asString());
    }

    /** @return le champ {@code error} d'une réponse d'erreur OAuth 2 */
    public static String erreur(HttpResponse<String> reponse) {
        return JSON.readTree(reponse.body()).path("error").asString();
    }

    /** Lit les revendications d'un JWT, sans vérifier la signature (rôle des tests de validation). */
    public static JsonNode revendications(String jwt) {
        String charge = jwt.split("\\.")[1];
        return JSON.readTree(Base64.getUrlDecoder().decode(charge));
    }

    private HttpResponse<String> envoyer(HttpRequest requete) {
        HttpRequest.Builder avecCookies = HttpRequest.newBuilder(requete, (nom, valeur) -> true);
        if (!cookies.isEmpty()) {
            avecCookies.header("Cookie", cookies.entrySet().stream()
                .map(c -> c.getKey() + "=" + c.getValue())
                .collect(Collectors.joining("; ")));
        }
        try {
            HttpResponse<String> reponse = http.send(avecCookies.build(), HttpResponse.BodyHandlers.ofString());
            reponse.headers().allValues("Set-Cookie").forEach(this::retenirCookie);
            return reponse;
        } catch (IOException e) {
            throw new IllegalStateException("Keycloak injoignable", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Appel à Keycloak interrompu", e);
        }
    }

    /** {@code NOM=valeur; Path=…; Max-Age=0} : Keycloak supprime un cookie par une valeur vide ou Max-Age=0. */
    private void retenirCookie(String entete) {
        String[] attributs = entete.split(";");
        String[] nomValeur = attributs[0].split("=", 2);
        String nom = nomValeur[0].trim();
        String valeur = nomValeur.length > 1 ? nomValeur[1].trim() : "";
        boolean supprime = valeur.isEmpty()
            || entete.toLowerCase(Locale.ROOT).replace(" ", "").contains("max-age=0");
        if (supprime) {
            cookies.remove(nom);
        } else {
            cookies.put(nom, valeur);
        }
    }
}
