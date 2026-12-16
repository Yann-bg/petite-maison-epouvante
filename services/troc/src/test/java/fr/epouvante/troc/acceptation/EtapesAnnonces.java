package fr.epouvante.troc.acceptation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import fr.epouvante.troc.annonce.moderation.ModerationAutomatique;
import fr.epouvante.troc.support.Annonces;
import fr.epouvante.troc.support.ClientApi;
import fr.epouvante.troc.support.ConsommateurEspion;
import fr.epouvante.troc.support.JetonsSignes;
import io.cucumber.java.After;
import io.cucumber.java.fr.Alors;
import io.cucumber.java.fr.Et;
import io.cucumber.java.fr.Quand;
import io.cucumber.java.fr.Étantdonné;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Traduction des phrases Gherkin en appels HTTP réels. Une instance par scénario (portée Cucumber) :
 * aucun état ne passe d'un scénario à l'autre.
 */
public class EtapesAnnonces {

    private static final String ANNONCES = "/api/troc/annonces";
    private static final String MODERATION = "/api/troc/moderation/annonces";
    private static final String DESCRIPTION = "Figurine de 30 cm, boîte d'origine, jamais déballée.";

    @Autowired
    private JsonMapper json;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ModerationAutomatique moderation;

    @Autowired
    private KafkaConnectionDetails connexionKafka;

    @Value("${local.server.port}")
    private int port;

    private ClientApi api;
    private String jeton;
    private final List<String> auteurs = new ArrayList<>();
    private ResponseEntity<String> reponse;
    private ConsommateurEspion kafka;
    private String idAnnonce;

    private ClientApi api() {
        if (api == null) {
            api = new ClientApi(port);
        }
        return api;
    }

    private String nouveauMembre() {
        String auteur = "membre-" + (auteurs.size() + 1);
        auteurs.add(auteur);
        return JetonsSignes.membre(auteur);
    }

    private ResponseEntity<String> publier(String corps, String jetonAuteur) {
        return api().post(ANNONCES, corps, jetonAuteur);
    }

    private JsonNode corps() {
        return json.readTree(reponse.getBody());
    }

    @After
    public void fermer() {
        if (kafka != null) {
            kafka.close();
        }
    }

    // ----- Contexte -----------------------------------------------------------------------------------

    @Étantdonné("{int} annonces publiées et {int} annonce à vérifier")
    public void annoncesPublieesEtAVerifier(int publiees, int aVerifier) {
        for (int i = 0; i < publiees; i++) {
            assertThat(publier(Annonces.conforme("FIGURINES"), nouveauMembre()).getStatusCode().value()).isEqualTo(201);
        }
        for (int i = 0; i < aVerifier; i++) {
            publier(Annonces.json("Figurine contrefaçon Orc", DESCRIPTION, "DON", "FIGURINES"), nouveauMembre());
        }
    }

    @Étantdonné("une annonce publiée en {string} et une en {string}")
    public void uneAnnoncePublieeDansChaqueCategorie(String premiere, String seconde) {
        publier(Annonces.conforme(premiere), nouveauMembre());
        publier(Annonces.conforme(seconde), nouveauMembre());
    }

    @Étantdonné("un membre authentifié")
    public void unMembreAuthentifie() {
        jeton = nouveauMembre();
    }

    @Étantdonné("un internaute non authentifié")
    public void unInternauteNonAuthentifie() {
        jeton = null;
    }

    /** Le mot « que » peut être lu comme faisant partie du mot-clé « Étant donné que » ou du texte. */
    @Étantdonné("^(?:que )?le terme \"([^\"]+)\" est dans la liste des termes sensibles$")
    public void leTermeEstSensible(String terme) {
        assertThat(moderation.termesSensibles()).contains(terme);
    }

    // ----- Actions ------------------------------------------------------------------------------------

    @Quand("un internaute non authentifié consulte les annonces")
    public void consulterLesAnnonces() {
        reponse = api().get(ANNONCES);
    }

    @Quand("un internaute consulte les annonces de la catégorie {string}")
    public void consulterUneCategorie(String categorie) {
        reponse = api().get(ANNONCES + "?categorie=" + categorie);
    }

    @Quand("il propose en {string} la {string} dans la catégorie {string}")
    public void proposer(String type, String titre, String categorie) {
        reponse = publier(Annonces.json(titre, DESCRIPTION, type, categorie), jeton);
    }

    @Quand("il propose une annonce")
    public void proposerUneAnnonce() {
        reponse = publier(Annonces.conforme("FIGURINES"), jeton);
    }

    @Quand("il propose une annonce dont la description contient {string}")
    public void proposerAvecDescription(String extrait) {
        reponse = publier(Annonces.json("Figurine Orc édition festival", "Pour l'échange, contactez-moi : " + extrait,
            "DON", "FIGURINES"), jeton);
    }

    @Quand("il propose une annonce sans catégorie")
    public void proposerSansCategorie() {
        reponse = publier(Annonces.conforme("FIGURINES").replace(",\"categorie\":\"FIGURINES\"", ""), jeton);
    }

    @Quand("un membre propose une annonce dont le titre contient {string}")
    public void unMembreProposeAvecTitre(String extrait) {
        ecouterKafka();
        reponse = publier(Annonces.json("Figurine " + extrait + " Orc", DESCRIPTION, "DON", "FIGURINES"), nouveauMembre());
    }

    @Quand("un membre propose une annonce sans terme sensible")
    public void unMembreProposeUneAnnonceConforme() {
        ecouterKafka();
        reponse = publier(Annonces.conforme("FIGURINES"), nouveauMembre());
    }

    // ----- US-04 : file de modération -------------------------------------------------------------------

    @Étantdonné("une annonce au statut {string}")
    public void uneAnnonceAuStatut(String statut) {
        // Seule la modération automatique produit une annonce à vérifier : un terme sensible dans le titre
        ResponseEntity<String> proposee = publier(Annonces.json("Figurine contrefaçon Orc", DESCRIPTION, "DON", "FIGURINES"),
            nouveauMembre());
        assertThat(json.readTree(proposee.getBody()).get("statut").asString()).isEqualTo(statut);
        idAnnonce = json.readTree(proposee.getBody()).get("id").asString();
    }

    @Quand("un modérateur la valide")
    public void unModerateurLaValide() {
        ecouterKafka();
        reponse = api().post(MODERATION + "/" + idAnnonce + "/validation", JetonsSignes.moderateur("moderateur"));
    }

    @Quand("un modérateur la refuse avec le motif {string}")
    public void unModerateurLaRefuse(String motif) {
        reponse = api().post(MODERATION + "/" + idAnnonce + "/refus", "{\"motif\":\"%s\"}".formatted(motif),
            JetonsSignes.moderateur("moderateur"));
    }

    @Étantdonné("un membre authentifié sans le rôle {string}")
    public void unMembreSansLeRole(String role) {
        unMembreAuthentifie();
        assertThat(role).isNotEqualTo("MEMBRE");
    }

    @Quand("il consulte la file de modération")
    public void consulterLaFileDeModeration() {
        reponse = api().get(MODERATION, jeton);
    }

    @Alors("son statut devient {string}")
    public void sonStatutDevient(String statut) {
        assertThat(reponse.getStatusCode().value()).isEqualTo(200);
        assertThat(corps().get("statut").asString()).isEqualTo(statut);
        assertThat(jdbc.queryForObject("select statut from annonce where id = ?::uuid", String.class, idAnnonce))
            .as("statut enregistré en base").isEqualTo(statut);
    }

    private void ecouterKafka() {
        kafka = new ConsommateurEspion(String.join(",", connexionKafka.getBootstrapServers()));
    }

    // ----- Résultats ----------------------------------------------------------------------------------

    @Alors("il reçoit une réponse {int} contenant {int} annonces")
    public void reponseContenant(int statut, int nombre) {
        assertThat(reponse.getStatusCode().value()).isEqualTo(statut);
        assertThat(corps().get("contenu")).hasSize(nombre);
    }

    @Et("aucune annonce ne contient l'identifiant de son auteur")
    public void aucunAuteurExpose() {
        assertThat(auteurs).isNotEmpty();
        for (JsonNode annonce : corps().get("contenu")) {
            assertThat(annonce.has("auteur")).isFalse();
            auteurs.forEach(auteur -> assertThat(annonce.toString()).doesNotContain(auteur));
        }
    }

    @Alors("il reçoit uniquement l'annonce de la catégorie {string}")
    public void uniquementLaCategorie(String categorie) {
        assertThat(reponse.getStatusCode().value()).isEqualTo(200);
        assertThat(corps().get("contenu")).hasSize(1);
        assertThat(corps().get("contenu").get(0).get("categorie").asString()).isEqualTo(categorie);
    }

    @Alors("l'annonce est créée avec la réponse {int}")
    public void creeeAvecLaReponse(int statut) {
        assertThat(reponse.getStatusCode().value()).isEqualTo(statut);
        assertThat(reponse.getHeaders().getLocation()).isNotNull();
    }

    @Et("son statut est {string}")
    @Alors("l'annonce est créée avec le statut {string}")
    public void sonStatutEst(String statut) {
        assertThat(reponse.getStatusCode().value()).isEqualTo(201);
        assertThat(corps().get("statut").asString()).isEqualTo(statut);
    }

    @Alors("la requête est refusée avec la réponse {int}")
    public void refuseeAvec(int statut) {
        assertThat(reponse.getStatusCode().value()).isEqualTo(statut);
        assertThat(jdbc.queryForObject("select count(*) from annonce", Integer.class)).isZero();
    }

    @Alors("la requête est refusée avec la réponse {int} et le motif {string}")
    public void refuseeAvecLeMotif(int statut, String motif) {
        refuseeAvec(statut);
        assertThat(corps().get("title").asString()).isEqualTo(motif);
    }

    @Alors("la requête est refusée avec la réponse {int} indiquant le champ {string}")
    public void refuseeIndiquantLeChamp(int statut, String champ) {
        refuseeAvec(statut);
        assertThat(corps().get("champs").has(champ)).isTrue();
    }

    @Et("aucun événement {string} n'est émis")
    public void aucunEvenementEmis(String type) {
        String id = corps().get("id").asString();
        assertThat(jdbc.queryForObject("select count(*) from outbox_evenement where cle = ?", Integer.class, id)).isZero();
        assertThat(kafka.tous(message -> message.topic().equals(type) && id.equals(message.key()), Duration.ofSeconds(2)))
            .isEmpty();
    }

    @Et("un événement {string} est émis")
    public void unEvenementEmis(String type) {
        String id = corps().get("id").asString();
        assertThat(kafka.attendre(message -> message.topic().equals(type) && id.equals(message.key()), Duration.ofSeconds(15)))
            .isPresent();
    }
}
