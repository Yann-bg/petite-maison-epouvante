package fr.epouvante.keycloak;

import static fr.epouvante.keycloak.support.NavigateurOidc.erreur;
import static fr.epouvante.keycloak.support.NavigateurOidc.revendications;
import static fr.epouvante.keycloak.support.ServeurKeycloak.identifiantAleatoire;
import static fr.epouvante.keycloak.support.ServeurKeycloak.motDePasseAleatoire;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import fr.epouvante.keycloak.support.NavigateurOidc;
import fr.epouvante.keycloak.support.NavigateurOidc.Jetons;
import fr.epouvante.keycloak.support.ServeurKeycloak;
import tools.jackson.databind.JsonNode;

/**
 * Le realm versionné, importé par un Keycloak réel, se comporte comme le décrit keycloak/README.md : jetons
 * acceptés par les services, rôles, flux autorisés et refusés, politique de mots de passe, force brute.
 */
@DisplayName("Realm epouvante")
class RealmEpouvanteIT {

    private static List<String> textes(JsonNode tableau) {
        List<String> valeurs = new ArrayList<>();
        tableau.forEach(valeur -> valeurs.add(valeur.asString()));
        return valeurs;
    }

    @Nested
    @DisplayName("jeton d'accès d'un membre")
    class JetonDAcces {

        private final String identifiant = identifiantAleatoire("alice");
        private final String motDePasse = motDePasseAleatoire();
        private final String sujet = ServeurKeycloak.creerCompte(identifiant, motDePasse);
        private final Jetons jetons = NavigateurOidc.connexion(identifiant, motDePasse);
        private final JsonNode acces = revendications(jetons.acces());

        @Test
        @DisplayName("est émis par le realm pour les API troc et notification")
        void estEmisPourLesDeuxServices() {
            assertThat(acces.get("iss").asString()).isEqualTo(ServeurKeycloak.adresseRealm());
            assertThat(textes(acces.get("aud"))).containsExactlyInAnyOrder("troc", "notification");
            assertThat(acces.get("azp").asString()).isEqualTo(ServeurKeycloak.CLIENT_FRONTEND);
            assertThat(acces.get("sub").asString()).isEqualTo(sujet);
        }

        @Test
        @DisplayName("un compte créé sans rôle explicite reçoit MEMBRE, et seulement lui (inscription libre)")
        void unNouveauCompteEstMembre() {
            assertThat(textes(acces.at("/realm_access/roles"))).containsExactly("MEMBRE");
        }

        @Test
        @DisplayName("ne contient aucune donnée personnelle : seulement l'identifiant opaque sub (RGPD, minimisation)")
        void neContientAucuneDonneePersonnelle() {
            assertThat(acces.propertyNames())
                .doesNotContain("email", "name", "given_name", "family_name", "preferred_username");
            assertThat(acces.toString()).doesNotContain(identifiant);
        }

        @Test
        @DisplayName("expire au bout de 5 minutes")
        void expireAuBoutDeCinqMinutes() {
            assertThat(acces.get("exp").asLong() - acces.get("iat").asLong()).isEqualTo(300);
        }

        @Test
        @DisplayName("le jeton d'identité donne le pseudonyme à l'interface, et à elle seule")
        void leJetonDIdentiteEstPourLInterface() {
            JsonNode identite = revendications(jetons.identite());

            assertThat(identite.get("preferred_username").asString()).isEqualTo(identifiant);
            assertThat(identite.get("aud").asString()).isEqualTo(ServeurKeycloak.CLIENT_FRONTEND);
        }

        @Test
        @DisplayName("le jeton d'identité porte les rôles : l'interface décide seule de l'affichage (userinfo ne les a pas)")
        void leJetonDIdentitePorteLesRoles() {
            assertThat(textes(revendications(jetons.identite()).at("/realm_access/roles"))).containsExactly("MEMBRE");
        }
    }

    @Nested
    @DisplayName("modérateur")
    class Moderateur {

        /**
         * Le rôle par défaut est retiré : sans cela, le compte serait MEMBRE par l'inscription et le test passerait
         * même si MODERATEUR n'était pas composite (défaut révélé par le contrôle par mutation).
         */
        @Test
        @DisplayName("MODERATEUR est composite de MEMBRE : un modérateur peut aussi publier")
        void unModerateurEstAussiMembre() {
            String identifiant = identifiantAleatoire("modo");
            String motDePasse = motDePasseAleatoire();
            String idCompte = ServeurKeycloak.creerCompte(identifiant, motDePasse);
            ServeurKeycloak.retirerRole(idCompte, "default-roles-epouvante");
            ServeurKeycloak.attribuerRole(idCompte, "MODERATEUR");

            JsonNode acces = revendications(NavigateurOidc.connexion(identifiant, motDePasse).acces());

            assertThat(textes(acces.at("/realm_access/roles"))).containsExactlyInAnyOrder("MEMBRE", "MODERATEUR");
        }

        @Test
        @DisplayName("le jeton d'identité d'un modérateur porte MODERATEUR : l'interface affiche la modération")
        void leJetonDIdentiteDuModerateur() {
            String identifiant = identifiantAleatoire("modo");
            String motDePasse = motDePasseAleatoire();
            ServeurKeycloak.attribuerRole(ServeurKeycloak.creerCompte(identifiant, motDePasse), "MODERATEUR");

            JsonNode identite = revendications(NavigateurOidc.connexion(identifiant, motDePasse).identite());

            assertThat(textes(identite.at("/realm_access/roles"))).containsExactlyInAnyOrder("MEMBRE", "MODERATEUR");
        }
    }

    /** Mêmes règles que spring.security.oauth2.resourceserver.jwt dans application.yaml de chaque service. */
    @Nested
    @DisplayName("validation par les services")
    class ValidationParLesServices {

        private final String motDePasse = motDePasseAleatoire();
        private final String identifiant = identifiantAleatoire("bruno");
        private final String sujet = ServeurKeycloak.creerCompte(identifiant, motDePasse);
        private final Jetons jetons = NavigateurOidc.connexion(identifiant, motDePasse);

        private NimbusJwtDecoder decodeurDuService(String audience) {
            NimbusJwtDecoder decodeur = NimbusJwtDecoder.withJwkSetUri(ServeurKeycloak.pointJwks())
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();
            decodeur.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(ServeurKeycloak.adresseRealm()),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD, aud -> aud != null && aud.contains(audience))));
            return decodeur;
        }

        @ParameterizedTest(name = "service {0}")
        @ValueSource(strings = {"troc", "notification"})
        @DisplayName("le jeton d'accès passe la vérification du service : signature RS256 (JWKS), émetteur, audience")
        void leJetonDAccesEstAccepte(String service) {
            Jwt jwt = decodeurDuService(service).decode(jetons.acces());

            assertThat(jwt.getSubject()).isEqualTo(sujet);
            assertThat(jwt.getHeaders()).containsEntry("alg", "RS256");
        }

        @ParameterizedTest(name = "service {0}")
        @ValueSource(strings = {"troc", "notification"})
        @DisplayName("le jeton d'identité n'ouvre pas les API (audience epouvante-frontend)")
        void leJetonDIdentiteEstRefuse(String service) {
            NimbusJwtDecoder decodeur = decodeurDuService(service);
            String identite = jetons.identite();

            assertThatThrownBy(() -> decodeur.decode(identite)).isInstanceOf(JwtValidationException.class);
        }
    }

    @Nested
    @DisplayName("client epouvante-frontend")
    class ClientFrontend {

        private final NavigateurOidc navigateur = new NavigateurOidc();

        private String redirection(Map<String, String> parametres) {
            HttpResponse<String> reponse = navigateur.autoriser(parametres);
            assertThat(reponse.statusCode()).isEqualTo(302);
            return reponse.headers().firstValue("Location").orElseThrow();
        }

        @Test
        @DisplayName("PKCE est obligatoire : une demande sans code_challenge est refusée")
        void pkceObligatoire() {
            Map<String, String> demande = navigateur.demandeConforme();
            demande.remove("code_challenge");
            demande.remove("code_challenge_method");

            assertThat(redirection(demande)).contains("error=invalid_request").doesNotContain("code=");
        }

        @Test
        @DisplayName("PKCE en méthode plain est refusé : S256 seulement")
        void pkcePlainRefuse() {
            Map<String, String> demande = navigateur.demandeConforme();
            demande.put("code_challenge", navigateur.verificateur());
            demande.put("code_challenge_method", "plain");

            assertThat(redirection(demande)).contains("error=invalid_request").doesNotContain("code=");
        }

        @Test
        @DisplayName("le flux implicite est refusé (jeton jamais exposé dans l'URL)")
        void fluxImpliciteRefuse() {
            Map<String, String> demande = navigateur.demandeConforme();
            demande.put("response_type", "token");
            demande.put("nonce", "n");

            assertThat(redirection(demande)).contains("error=unauthorized_client").doesNotContain("access_token");
        }

        @Test
        @DisplayName("une adresse de retour non déclarée est refusée sans redirection (vol de code)")
        void adresseDeRetourNonDeclareeRefusee() {
            Map<String, String> demande = navigateur.demandeConforme();
            demande.put("redirect_uri", "https://pirate.example/");

            HttpResponse<String> reponse = navigateur.autoriser(demande);

            assertThat(reponse.statusCode()).isEqualTo(400);
            assertThat(reponse.headers().firstValue("Location")).isEmpty();
        }

        @Test
        @DisplayName("un code intercepté est inutilisable sans le vérificateur PKCE")
        void codeSansLeBonVerificateurRefuse() {
            String motDePasse = motDePasseAleatoire();
            String identifiant = identifiantAleatoire("chloe");
            ServeurKeycloak.creerCompte(identifiant, motDePasse);
            String code = navigateur.code(identifiant, motDePasse).orElseThrow();

            HttpResponse<String> reponse = navigateur.echanger(code, "verificateur-d-un-attaquant-0123456789-abcdefgh");

            assertThat(reponse.statusCode()).isEqualTo(400);
            assertThat(erreur(reponse)).isEqualTo("invalid_grant");
        }

        @Test
        @DisplayName("un code d'autorisation ne sert qu'une fois")
        void codeAUsageUnique() {
            String motDePasse = motDePasseAleatoire();
            String identifiant = identifiantAleatoire("denis");
            ServeurKeycloak.creerCompte(identifiant, motDePasse);
            String code = navigateur.code(identifiant, motDePasse).orElseThrow();
            navigateur.jetons(navigateur.echanger(code, navigateur.verificateur()));

            HttpResponse<String> rejeu = navigateur.echanger(code, navigateur.verificateur());

            assertThat(rejeu.statusCode()).isEqualTo(400);
            assertThat(erreur(rejeu)).isEqualTo("invalid_grant");
        }

        @Test
        @DisplayName("le mot de passe ne peut pas être envoyé directement au point de jeton (grant password)")
        void grantPasswordRefuse() {
            String motDePasse = motDePasseAleatoire();
            String identifiant = identifiantAleatoire("emma");
            ServeurKeycloak.creerCompte(identifiant, motDePasse);

            HttpResponse<String> reponse = navigateur.pointJeton(Map.of("grant_type", "password",
                "client_id", ServeurKeycloak.CLIENT_FRONTEND, "username", identifiant, "password", motDePasse));

            assertThat(reponse.statusCode()).isEqualTo(400);
            assertThat(erreur(reponse)).isEqualTo("unauthorized_client");
        }

        @Test
        @DisplayName("admin-cli est désactivé dans ce realm : pas de contournement par un autre client")
        void adminCliDesactive() {
            String motDePasse = motDePasseAleatoire();
            String identifiant = identifiantAleatoire("fanny");
            ServeurKeycloak.creerCompte(identifiant, motDePasse);

            HttpResponse<String> reponse = navigateur.pointJeton(Map.of("grant_type", "password",
                "client_id", "admin-cli", "username", identifiant, "password", motDePasse));

            assertThat(erreur(reponse)).isEqualTo("invalid_client");
            assertThat(reponse.body()).doesNotContain("access_token");
        }
    }

    @Nested
    @DisplayName("session")
    class Session {

        @Test
        @DisplayName("le jeton de rafraîchissement est à usage unique (rotation) : un jeton volé puis rejoué est refusé")
        void rotationDuJetonDeRafraichissement() {
            String motDePasse = motDePasseAleatoire();
            String identifiant = identifiantAleatoire("gaspard");
            ServeurKeycloak.creerCompte(identifiant, motDePasse);
            NavigateurOidc navigateur = new NavigateurOidc();
            String rafraichissement = NavigateurOidc.connexion(identifiant, motDePasse).rafraichissement();
            Map<String, String> demande = Map.of("grant_type", "refresh_token",
                "client_id", ServeurKeycloak.CLIENT_FRONTEND, "refresh_token", rafraichissement);

            HttpResponse<String> premier = navigateur.pointJeton(demande);
            HttpResponse<String> rejeu = navigateur.pointJeton(demande);

            assertThat(premier.statusCode()).isEqualTo(200);
            assertThat(rejeu.statusCode()).isEqualTo(400);
            assertThat(erreur(rejeu)).isEqualTo("invalid_grant");
        }
    }

    @Nested
    @DisplayName("politique de mots de passe")
    class PolitiqueMotsDePasse {

        private final String identifiant = identifiantAleatoire("compte-politique");
        private final String motDePasseInitial = motDePasseAleatoire();
        private final String idCompte = ServeurKeycloak.creerCompte(identifiant, motDePasseInitial);

        @ParameterizedTest(name = "« {0} »")
        @ValueSource(strings = {"onze-carac1", "", "        "})
        @DisplayName("moins de 12 caractères : refusé")
        void tropCourt(String motDePasse) {
            assertThat(ServeurKeycloak.changerMotDePasse(idCompte, motDePasse).statusCode()).isEqualTo(400);
        }

        @Test
        @DisplayName("12 caractères : accepté")
        void douzeCaracteres() {
            assertThat(ServeurKeycloak.changerMotDePasse(idCompte, "douze-carac1").statusCode()).isEqualTo(204);
        }

        @Test
        @DisplayName("plus de 128 caractères : refusé (borne le coût du hachage)")
        void tropLong() {
            assertThat(ServeurKeycloak.changerMotDePasse(idCompte, "x".repeat(129)).statusCode()).isEqualTo(400);
        }

        @Test
        @DisplayName("identique à l'identifiant : refusé")
        void identiqueALIdentifiant() {
            assertThat(ServeurKeycloak.changerMotDePasse(idCompte, identifiant).statusCode()).isEqualTo(400);
        }

        @Test
        @DisplayName("identique à l'adresse e-mail : refusé")
        void identiqueALEmail() {
            assertThat(ServeurKeycloak.changerMotDePasse(idCompte, identifiant + "@exemple.test").statusCode())
                .isEqualTo(400);
        }

        @Test
        @DisplayName("un des 3 derniers mots de passe : refusé")
        void historique() {
            assertThat(ServeurKeycloak.changerMotDePasse(idCompte, motDePasseInitial).statusCode()).isEqualTo(400);
        }
    }

    @Nested
    @DisplayName("protection contre la force brute")
    class ForceBrute {

        @Test
        @DisplayName("après 5 échecs, le compte est bloqué : même le bon mot de passe est refusé, sans le révéler")
        void blocageApresCinqEchecs() {
            String motDePasse = motDePasseAleatoire();
            String identifiant = identifiantAleatoire("cible");
            String idCompte = ServeurKeycloak.creerCompte(identifiant, motDePasse);
            NavigateurOidc attaquant = new NavigateurOidc();
            for (int essai = 1; essai <= 5; essai++) {
                assertThat(attaquant.code(identifiant, "mauvais-mot-de-passe-" + essai)).isEmpty();
            }
            String messageMauvaisMotDePasse = attaquant.messageDuDernierRefus();
            NavigateurOidc membre = new NavigateurOidc();

            assertThat(membre.code(identifiant, motDePasse)).isEmpty();
            assertThat(ServeurKeycloak.etatForceBrute(idCompte).get("disabled").asBoolean()).isTrue();
            assertThat(membre.messageDuDernierRefus())
                .as("le blocage n'est pas révélé : même message qu'un mauvais mot de passe")
                .isNotBlank()
                .isEqualTo(messageMauvaisMotDePasse);
        }

        @Test
        @DisplayName("un compte sans échec n'est pas bloqué (témoin)")
        void temoin() {
            String motDePasse = motDePasseAleatoire();
            String identifiant = identifiantAleatoire("temoin");
            String idCompte = ServeurKeycloak.creerCompte(identifiant, motDePasse);

            assertThat(new NavigateurOidc().code(identifiant, motDePasse)).isPresent();
            assertThat(ServeurKeycloak.etatForceBrute(idCompte).get("disabled").asBoolean()).isFalse();
        }
    }
}
