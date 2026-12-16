package fr.epouvante.notification.acceptation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.MessageListenerContainer;

import fr.epouvante.notification.support.ClientApi;
import fr.epouvante.notification.support.Evenements;
import fr.epouvante.notification.support.Evenements.Publication;
import fr.epouvante.notification.support.JetonsSignes;
import io.cucumber.java.After;
import io.cucumber.java.fr.Alors;
import io.cucumber.java.fr.Et;
import io.cucumber.java.fr.Quand;
import io.cucumber.java.fr.Étantdonné;
import io.micrometer.core.instrument.MeterRegistry;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Traduction des phrases Gherkin en appels réels : API HTTP du service, messages Kafka écrits comme les écrit
 * le service troc. Une instance par scénario (portée Cucumber) : aucun état ne passe d'un scénario à l'autre.
 */
public class EtapesNotifications {

    private static final String NOTIFICATIONS = "/api/notifications";
    private static final String CENTRES_INTERET = "/api/notifications/centres-interet";
    private static final Duration DELAI = Duration.ofSeconds(20);

    @Autowired
    private JsonMapper json;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private KafkaConnectionDetails connexionKafka;

    @Autowired
    private KafkaListenerEndpointRegistry ecouteurs;

    @Autowired
    private MeterRegistry metriques;

    @Value("${local.server.port}")
    private int port;

    private ClientApi api;
    private Evenements evenements;
    private String membreCourant;
    private ResponseEntity<String> reponse;
    private final List<Publication> publications = new ArrayList<>();

    // ----- Outils ----------------------------------------------------------------------------------

    private ClientApi api() {
        if (api == null) {
            api = new ClientApi(port);
        }
        return api;
    }

    private Evenements evenements() {
        if (evenements == null) {
            evenements = new Evenements(String.join(",", connexionKafka.getBootstrapServers()));
        }
        return evenements;
    }

    /** « Chloé » devient le sujet « membre-chloe » : stable, sans accent, propre au scénario. */
    private static String sujet(String prenom) {
        String sansAccent = Normalizer.normalize(prenom, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return "membre-" + sansAccent.toLowerCase(Locale.ROOT);
    }

    private static String jeton(String prenom) {
        return JetonsSignes.membre(sujet(prenom));
    }

    private JsonNode notificationsDe(String prenom) {
        ResponseEntity<String> liste = api().get(NOTIFICATIONS, jeton(prenom));
        assertThat(liste.getStatusCode()).isEqualTo(HttpStatus.OK);
        return json.readTree(liste.getBody());
    }

    /** Le traitement d'un événement est atomique : une fois son identifiant enregistré, tout est créé. */
    private void attendreLeTraitement(Publication publication) {
        await().atMost(DELAI).until(() -> jdbc.queryForObject(
            "select count(*) from evenement_traite where id_evenement = ?", Integer.class, publication.idEvenement()) == 1);
    }

    private MessageListenerContainer consommateur() {
        return ecouteurs.getListenerContainer("annonces-publiees");
    }

    private double doublons() {
        return metriques.counter("notification.evenements.recus", "resultat", "doublon").count();
    }

    @After
    public void nettoyer() {
        // Un scénario interrompu ne laisse jamais le consommateur arrêté pour les suivants
        if (!consommateur().isRunning()) {
            consommateur().start();
        }
        if (evenements != null) {
            evenements.close();
        }
    }

    // ----- US-05 : centres d'intérêt -----------------------------------------------------------------

    @Étantdonné("un membre authentifié")
    public void unMembreAuthentifie() {
        membreCourant = "membre-" + UUID.randomUUID();
    }

    @Quand("il choisit les centres d'intérêt {string} et {string}")
    public void ilChoisit(String premiere, String seconde) {
        reponse = api().put(CENTRES_INTERET, "{\"categories\":[\"%s\",\"%s\"]}".formatted(premiere, seconde),
            JetonsSignes.membre(membreCourant));
        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Alors("ses centres d'intérêt sont {string} et {string}")
    public void sesCentresInteretSont(String premiere, String seconde) {
        ResponseEntity<String> lus = api().get(CENTRES_INTERET, JetonsSignes.membre(membreCourant));
        assertThat(lus.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(lus.getBody()).get("categories").valueStream().map(JsonNode::asString))
            .containsExactlyInAnyOrder(premiere, seconde);
    }

    @Quand("un membre choisit le centre d'intérêt {string}")
    public void unMembreChoisit(String categorie) {
        reponse = api().put(CENTRES_INTERET, "{\"categories\":[\"%s\"]}".formatted(categorie),
            JetonsSignes.membre("membre-" + UUID.randomUUID()));
    }

    @Alors("la requête est refusée avec la réponse {int}")
    public void laRequeteEstRefusee(int statut) {
        assertThat(reponse.getStatusCode().value()).isEqualTo(statut);
    }

    // ----- US-06 : notification par centre d'intérêt -------------------------------------------------

    @Étantdonné("^\"([^\"]+)\" intéressée? par \"([^\"]+)\"$")
    public void interessePar(String prenom, String categorie) {
        ResponseEntity<String> choix = api().put(CENTRES_INTERET, "{\"categories\":[\"%s\"]}".formatted(categorie),
            jeton(prenom));
        assertThat(choix.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Quand("{string} publie une annonce dans la catégorie {string}")
    public void publie(String prenom, String categorie) {
        publications.add(evenements().publier(sujet(prenom), categorie, "Figurine Orc édition festival"));
    }

    /** Deux formulations dans le backlog : « reçoit une notification » et « ... mentionnant le titre de l'annonce ». */
    @Alors("^\"([^\"]+)\" reçoit une notification(?: mentionnant le titre de l'annonce)?$")
    public void recoitUneNotification(String prenom) {
        Publication publication = publications.getLast();
        await().atMost(DELAI).untilAsserted(() -> assertThat(notificationsDe(prenom).get("contenu").valueStream())
            .anySatisfy(notification -> {
                assertThat(notification.get("titre").asString()).isEqualTo(publication.titre());
                assertThat(notification.get("idAnnonce").asString()).isEqualTo(publication.idAnnonce().toString());
            }));
    }

    @Et("{string} ne reçoit aucune notification")
    public void neRecoitAucuneNotification(String prenom) {
        // Pas d'attente arbitraire : l'événement est d'abord traité de bout en bout, puis on vérifie l'absence
        attendreLeTraitement(publications.getLast());
        assertThat(notificationsDe(prenom).get("total").asInt()).isZero();
    }

    @Quand("l'événement de publication d'une annonce {string} est reçu deux fois")
    public void recuDeuxFois(String categorie) {
        double doublonsAvant = doublons();
        Publication publication = Publication.de(sujet("Chloé"), categorie, "Figurine Orc édition festival");
        evenements().envoyer(publication);
        evenements().envoyer(publication);
        publications.add(publication);
        await().atMost(DELAI).until(() -> doublons() > doublonsAvant);
    }

    @Alors("{string} a exactement une notification")
    public void aExactementUneNotification(String prenom) {
        assertThat(notificationsDe(prenom).get("total").asInt()).isEqualTo(1);
    }

    @Étantdonné("^(?:que )?le service de notification est arrêté$")
    public void leServiceEstArrete() {
        // Arrêt du consommateur Kafka du service : il quitte le groupe, ses offsets validés restent dans Kafka
        consommateur().stop();
        assertThat(consommateur().isRunning()).isFalse();
    }

    @Et("^(?:que )?le service de notification redémarre$")
    public void leServiceRedemarre() {
        // Pendant l'arrêt, l'événement est dans Kafka mais rien n'est traité
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(2)).until(() ->
            jdbc.queryForObject("select count(*) from evenement_traite", Integer.class) == 0);
        consommateur().start();
    }

    // ----- US-07 : liste des notifications -----------------------------------------------------------

    @Étantdonné("^(?:que )?\"([^\"]+)\" a (\\d+) notifications dont (\\d+) lue$")
    public void aDesNotifications(String prenom, int nombre, int lues) {
        Instant origine = Instant.parse("2026-12-16T09:00:00Z");
        for (int i = 0; i < nombre; i++) {
            Instant creeeLe = origine.plusSeconds(60L * i);
            jdbc.update("""
                insert into notification (id, destinataire, id_evenement, id_annonce, titre, categorie, creee_le, lue_le)
                values (?, ?, ?, ?, ?, 'FIGURINES', ?, ?)
                """, UUID.randomUUID(), sujet(prenom), UUID.randomUUID(), UUID.randomUUID(), "Annonce " + i,
                Timestamp.from(creeeLe), i < lues ? Timestamp.from(creeeLe) : null);
        }
        membreCourant = prenom;
    }

    @Quand("elle consulte ses notifications")
    public void elleConsulte() {
        reponse = api().get(NOTIFICATIONS, jeton(membreCourant));
    }

    @Alors("elle voit {int} notifications, de la plus récente à la plus ancienne, dont {int} non lues")
    public void elleVoit(int nombre, int nonLues) {
        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode page = json.readTree(reponse.getBody());
        List<JsonNode> contenu = page.get("contenu").valueStream().toList();
        assertThat(contenu).hasSize(nombre);
        assertThat(contenu).extracting(notification -> Instant.parse(notification.get("creeeLe").asString()))
            .isSortedAccordingTo((a, b) -> b.compareTo(a));
        assertThat(contenu).filteredOn(notification -> !notification.get("lue").asBoolean()).hasSize(nonLues);
        assertThat(page.get("nonLues").asInt()).isEqualTo(nonLues);
    }

    @Quand("{string} demande à marquer comme lue une notification d'{string}")
    public void demandeAMarquerCommeLue(String intrus, String proprietaire) {
        aDesNotifications(proprietaire, 1, 0);
        UUID id = jdbc.queryForObject("select id from notification where destinataire = ?", UUID.class,
            sujet(proprietaire));
        reponse = api().put(NOTIFICATIONS + "/" + id + "/lue", null, jeton(intrus));
        assertThat(jdbc.queryForObject("select lue_le is null from notification where id = ?", Boolean.class, id))
            .as("la notification d'Alice est restée non lue").isTrue();
    }
}
