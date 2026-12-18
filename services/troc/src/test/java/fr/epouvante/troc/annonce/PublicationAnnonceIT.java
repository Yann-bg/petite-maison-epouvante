package fr.epouvante.troc.annonce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import fr.epouvante.troc.support.Annonces;
import fr.epouvante.troc.support.ClientApi;
import fr.epouvante.troc.support.ConsommateurEspion;
import fr.epouvante.troc.support.ContratAnnoncePubliee;
import fr.epouvante.troc.support.IntegrationBase;
import fr.epouvante.troc.support.JetonsSignes;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Parcours complet, de la requête HTTP à Kafka : API, sécurité, PostgreSQL (Flyway, contraintes),
 * outbox et relais, sur des dépendances réelles.
 */
class PublicationAnnonceIT extends IntegrationBase {

    @Autowired
    private JsonMapper json;

    @Autowired
    private KafkaConnectionDetails connexionKafka;

    private ClientApi api;
    private ConsommateurEspion kafka;

    @BeforeEach
    void preparer() {
        api = new ClientApi(port);
        kafka = new ConsommateurEspion(String.join(",", connexionKafka.getBootstrapServers()));
    }

    @AfterEach
    void fermer() {
        kafka.close();
    }

    @Test
    void uneAnnonceConformeEstPublieeEtSonEvenementArriveDansKafka() {
        ResponseEntity<String> reponse = api.post("/api/troc/annonces", Annonces.conforme("FIGURINES"),
            JetonsSignes.membre("chloe"));

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode corps = json.readTree(reponse.getBody());
        String id = corps.get("id").asString();
        assertThat(corps.get("statut").asString()).isEqualTo("PUBLIEE");
        assertThat(reponse.getHeaders().getLocation()).hasPath("/api/troc/annonces/" + id);

        ConsumerRecord<String, String> message = kafka.attendre(m -> id.equals(m.key()), Duration.ofSeconds(15)).orElseThrow();
        JsonNode evenement = json.readTree(message.value());
        ContratAnnoncePubliee.verifier(json, evenement); // forme exacte du contrat partagé avec notification
        assertThat(evenement.get("idAnnonce").asString()).isEqualTo(id);
        assertThat(evenement.get("titre").asString()).isEqualTo("Figurine Orc édition festival");
        assertThat(evenement.get("categorie").asString()).isEqualTo("FIGURINES");
        assertThat(evenement.get("auteur").asString()).isEqualTo("chloe");
        assertThat(evenement.get("version").asInt()).isEqualTo(1);
        assertThat(ConsommateurEspion.enTete(message, "id-evenement")).isEqualTo(evenement.get("idEvenement").asString());
        assertThat(ConsommateurEspion.enTete(message, "traceparent")).as("contexte de trace propagé").isNotBlank();

        assertThat(jdbc.queryForObject("select statut from annonce where id = ?", String.class, UUID.fromString(id)))
            .isEqualTo("PUBLIEE");
        // Le relais marque l'événement après l'accusé de réception de Kafka, au commit de sa transaction :
        // le message peut être lu avant ce commit (échec constaté en CI le 18/12/2026). D'où l'attente.
        await("événement marqué publié après l'accusé de réception").atMost(Duration.ofSeconds(5))
            .untilAsserted(() -> assertThat(jdbc.queryForObject(
                "select publie_le is not null from outbox_evenement where cle = ?", Boolean.class, id)).isTrue());
    }

    @Test
    void uneAnnonceSignaleeNEmetAucunEvenement() {
        ResponseEntity<String> reponse = api.post("/api/troc/annonces", Annonces.json("Figurine contrefaçon Orc",
            "Figurine de 30 cm, boîte d'origine, jamais déballée.", "DON", "FIGURINES"), JetonsSignes.membre("chloe"));

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id = json.readTree(reponse.getBody()).get("id").asString();
        assertThat(json.readTree(reponse.getBody()).get("statut").asString()).isEqualTo("A_VERIFIER");
        assertThat(jdbc.queryForObject("select count(*) from outbox_evenement", Integer.class)).isZero();
        assertThat(kafka.tous(m -> id.equals(m.key()), Duration.ofSeconds(2))).isEmpty();
        assertThat(api.get("/api/troc/annonces/" + id).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void laConsultationPubliqueNeMontreQueLesAnnoncesPubliees() {
        String jeton = JetonsSignes.membre("chloe");
        api.post("/api/troc/annonces", Annonces.conforme("FIGURINES"), jeton);
        api.post("/api/troc/annonces", Annonces.conforme("FILMS"), jeton);
        api.post("/api/troc/annonces", Annonces.json("Figurine contrefaçon Orc",
            "Figurine de 30 cm, boîte d'origine, jamais déballée.", "DON", "FIGURINES"), jeton);

        JsonNode toutes = json.readTree(api.get("/api/troc/annonces").getBody());
        JsonNode figurines = json.readTree(api.get("/api/troc/annonces?categorie=FIGURINES").getBody());

        assertThat(toutes.get("total").asInt()).isEqualTo(2);
        assertThat(figurines.get("total").asInt()).isEqualTo(1);
        assertThat(figurines.get("contenu").get(0).get("categorie").asString()).isEqualTo("FIGURINES");
        assertThat(toutes.toString()).doesNotContain("chloe");
    }

    @Test
    void lesCoordonneesSontRefuseesSansRienEnregistrer() {
        ResponseEntity<String> reponse = api.post("/api/troc/annonces", Annonces.json("Figurine Orc édition festival",
            "Contactez-moi au 06 12 34 56 78 pour l'échange.", "DON", "FIGURINES"), JetonsSignes.membre("chloe"));

        assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(json.readTree(reponse.getBody()).get("title").asString()).isEqualTo("coordonnées interdites");
        assertThat(jdbc.queryForObject("select count(*) from annonce", Integer.class)).isZero();
    }
}
