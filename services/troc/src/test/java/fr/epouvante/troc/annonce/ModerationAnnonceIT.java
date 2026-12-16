package fr.epouvante.troc.annonce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import fr.epouvante.troc.support.Annonces;
import fr.epouvante.troc.support.ClientApi;
import fr.epouvante.troc.support.ConsommateurEspion;
import fr.epouvante.troc.support.ContratAnnoncePubliee;
import fr.epouvante.troc.support.IntegrationBase;
import fr.epouvante.troc.support.JetonsSignes;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * US-04 de bout en bout, sur PostgreSQL et Kafka réels : file de modération, validation suivie de
 * l'événement, refus motivé, décisions répétées ou simultanées, auto-modération.
 */
class ModerationAnnonceIT extends IntegrationBase {

    private static final String FILE = "/api/troc/moderation/annonces";
    private static final String DESCRIPTION = "Figurine de 30 cm, boîte d'origine, jamais déballée.";

    @Autowired
    private JsonMapper json;

    @Autowired
    private KafkaConnectionDetails connexionKafka;

    @Autowired
    private ServiceAnnonces service;

    @Autowired
    private AnnonceRepository depot;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private MeterRegistry metriques;

    @Autowired
    private PrometheusMeterRegistry prometheus;

    private ClientApi api;
    private ConsommateurEspion kafka;
    private final String modo = JetonsSignes.moderateur("modo");

    @BeforeEach
    void preparer() {
        api = new ClientApi(port);
        kafka = new ConsommateurEspion(String.join(",", connexionKafka.getBootstrapServers()));
    }

    @AfterEach
    void fermer() {
        kafka.close();
    }

    /** Annonce retenue par la modération automatique (terme sensible), proposée par {@code auteur}. */
    private String aVerifier(String auteur, String titre) {
        ResponseEntity<String> reponse = api.post("/api/troc/annonces",
            Annonces.json(titre, DESCRIPTION, "DON", "FIGURINES"), JetonsSignes.membre(auteur));
        JsonNode corps = json.readTree(reponse.getBody());
        assertThat(corps.get("statut").asString()).isEqualTo("A_VERIFIER");
        return corps.get("id").asString();
    }

    private String statut(String id) {
        return jdbc.queryForObject("select statut from annonce where id = ?", String.class, UUID.fromString(id));
    }

    private int evenements(String id) {
        return jdbc.queryForObject("select count(*) from outbox_evenement where cle = ?", Integer.class, id);
    }

    @Test
    void laFileMontreLesAnnoncesAVerifierDesPlusAnciennesAuxPlusRecentes() {
        String premiere = aVerifier("chloe", "Figurine contrefaçon Orc");
        String seconde = aVerifier("chloe", "Affiche bootleg Evil Ed");
        api.post("/api/troc/annonces", Annonces.conforme("FILMS"), JetonsSignes.membre("chloe"));

        ResponseEntity<String> reponse = api.get(FILE, modo);

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode file = json.readTree(reponse.getBody());
        assertThat(file.get("total").asInt()).as("l'annonce publiée n'est pas dans la file").isEqualTo(2);
        assertThat(file.get("contenu").get(0).get("id").asString()).isEqualTo(premiere);
        assertThat(file.get("contenu").get(1).get("id").asString()).isEqualTo(seconde);
        assertThat(reponse.getBody()).as("auteur jamais exposé").doesNotContain("chloe");
        assertThat(metriques.get("troc.moderation.en_attente").gauge().value()).isEqualTo(2);
    }

    @Test
    void uneAnnonceValideeEstPublieeEtSonEvenementPortLAuteurEtNonLeModerateur() {
        String id = aVerifier("chloe", "Figurine contrefaçon Orc");

        ResponseEntity<String> reponse = api.post(FILE + "/" + id + "/validation", modo);

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(json.readTree(reponse.getBody()).get("statut").asString()).isEqualTo("PUBLIEE");
        assertThat(statut(id)).isEqualTo("PUBLIEE");
        assertThat(jdbc.queryForObject("select moderee_par from annonce where id = ?", String.class, UUID.fromString(id)))
            .isEqualTo("modo");
        assertThat(api.get("/api/troc/annonces/" + id).getStatusCode()).as("visible du public").isEqualTo(HttpStatus.OK);

        ConsumerRecord<String, String> message = kafka.attendre(m -> id.equals(m.key()), Duration.ofSeconds(15)).orElseThrow();
        JsonNode evenement = json.readTree(message.value());
        ContratAnnoncePubliee.verifier(json, evenement);
        assertThat(evenement.get("auteur").asString()).isEqualTo("chloe");
        assertThat(evenement.get("titre").asString()).isEqualTo("Figurine contrefaçon Orc");
        assertThat(ConsommateurEspion.enTete(message, "traceparent")).as("trace de la décision propagée").isNotBlank();
        assertThat(evenements(id)).isEqualTo(1);

        // Noms exposés à Prometheus, tels que documentés (alertes, tableaux de bord)
        assertThat(prometheus.scrape())
            .containsPattern("troc_annonces_moderees_total\\{[^}]*decision=\"PUBLIEE\"[^}]*} [1-9]")
            .containsPattern("troc_moderation_en_attente\\{[^}]*} 0\\.0");
    }

    @Test
    void uneAnnonceRefuseeResteInvisibleEtNEmetAucunEvenement() {
        String id = aVerifier("chloe", "Figurine contrefaçon Orc");

        ResponseEntity<String> reponse = api.post(FILE + "/" + id + "/refus", "{\"motif\":\"objet interdit\"}", modo);

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(statut(id)).isEqualTo("REFUSEE");
        assertThat(jdbc.queryForObject("select motif_refus from annonce where id = ?", String.class, UUID.fromString(id)))
            .isEqualTo("objet interdit");
        assertThat(api.get("/api/troc/annonces/" + id).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(json.readTree(api.get(FILE, modo).getBody()).get("total").asInt()).as("sortie de la file").isZero();
        assertThat(evenements(id)).isZero();
        assertThat(kafka.tous(m -> id.equals(m.key()), Duration.ofSeconds(2))).isEmpty();
    }

    @Test
    void uneDecisionPriseNEstPasEcrasee() {
        String id = aVerifier("chloe", "Figurine contrefaçon Orc");
        api.post(FILE + "/" + id + "/refus", "{\"motif\":\"objet interdit\"}", modo);

        ResponseEntity<String> reponse = api.post(FILE + "/" + id + "/validation", JetonsSignes.moderateur("modo-2"));

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(reponse.getBody()).get("statut").asString()).isEqualTo("REFUSEE");
        assertThat(statut(id)).isEqualTo("REFUSEE");
        assertThat(evenements(id)).isZero();
    }

    @Test
    void unModerateurNeValidePasSaPropreAnnonce() {
        String id = aVerifier("modo", "Figurine contrefaçon Orc");

        ResponseEntity<String> reponse = api.post(FILE + "/" + id + "/validation", modo);

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(statut(id)).isEqualTo("A_VERIFIER");
        assertThat(evenements(id)).isZero();
    }

    @Test
    void unMembreSansLeRoleModerateurNePeutRienDecider() {
        String id = aVerifier("chloe", "Figurine contrefaçon Orc");
        String membre = JetonsSignes.membre("bruno");

        assertThat(api.get(FILE, membre).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(api.post(FILE + "/" + id + "/validation", membre).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(api.post(FILE + "/" + id + "/refus", "{\"motif\":\"objet interdit\"}", membre).getStatusCode())
            .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(statut(id)).isEqualTo("A_VERIFIER");
    }

    /**
     * Deux modérateurs décident en même temps. La validation lit l'annonce encore {@code A_VERIFIER}, puis un
     * refus est enregistré par une autre transaction avant qu'elle se termine. Le numéro de version
     * ({@code @Version}) fait échouer la validation : le refus est conservé et l'événement de la validation
     * annulée n'est jamais enregistré dans l'outbox.
     */
    @Test
    void deuxDecisionsSimultaneesNeSontPasAppliqueesToutesLesDeux() {
        String id = aVerifier("chloe", "Figurine contrefaçon Orc");
        UUID uuid = UUID.fromString(id);
        TransactionTemplate validation = new TransactionTemplate(transactions);
        TransactionTemplate refusConcurrent = new TransactionTemplate(transactions);
        refusConcurrent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertThatThrownBy(() -> validation.executeWithoutResult(etat -> {
            assertThat(depot.findById(uuid)).get().extracting(Annonce::getStatut).isEqualTo(StatutAnnonce.A_VERIFIER);
            refusConcurrent.executeWithoutResult(autre -> service.refuser(uuid, "modo-2", "objet interdit"));
            service.valider(uuid, "modo");
        })).isInstanceOf(ObjectOptimisticLockingFailureException.class);

        assertThat(statut(id)).isEqualTo("REFUSEE");
        assertThat(evenements(id)).as("événement annulé avec la validation").isZero();
    }

    /** Les contraintes de la base doublent les règles du domaine : même un script ne peut pas les contourner. */
    @Test
    void laBaseRefuseUnRefusSansMotifEtLAutoModeration() {
        String id = aVerifier("chloe", "Figurine contrefaçon Orc");
        UUID uuid = UUID.fromString(id);

        assertThatThrownBy(() -> jdbc.update("update annonce set statut = 'REFUSEE', moderee_par = 'modo', "
            + "moderee_le = now() where id = ?", uuid)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update annonce set statut = 'PUBLIEE', publiee_le = now(), "
            + "moderee_par = auteur, moderee_le = now() where id = ?", uuid)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("update annonce set statut = 'REFUSEE', motif_refus = 'objet interdit' "
            + "where id = ?", uuid)).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(statut(id)).isEqualTo("A_VERIFIER");
    }
}
