package fr.epouvante.troc.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.kafka.KafkaContainer;

import fr.epouvante.troc.support.Annonces;
import fr.epouvante.troc.support.ClientApi;
import fr.epouvante.troc.support.ConsommateurEspion;
import fr.epouvante.troc.support.IntegrationBase;
import fr.epouvante.troc.support.JetonsSignes;
import io.micrometer.core.instrument.MeterRegistry;
import tools.jackson.databind.json.JsonMapper;

/**
 * Valeur du transactional outbox face à une panne du broker (ENF-05, isolation des pannes) :
 * <ol>
 *   <li>Kafka est gelé : la publication d'une annonce réussit quand même, sans attendre le broker ;</li>
 *   <li>le relais échoue à le publier ({@code troc.outbox.echecs}), l'événement attend dans l'outbox
 *       ({@code troc.outbox.en_attente}) ;</li>
 *   <li>Kafka revient : l'événement est publié sans intervention, rien n'est perdu.</li>
 * </ol>
 */
class ResilienceKafkaIT extends IntegrationBase {

    @Autowired
    private KafkaContainer conteneurKafka;

    @Autowired
    private KafkaConnectionDetails connexionKafka;

    @Autowired
    private MeterRegistry metriques;

    @Autowired
    private JsonMapper json;

    @AfterEach
    void relancerKafka() {
        if (gele()) {
            DockerClientFactory.instance().client().unpauseContainerCmd(conteneurKafka.getContainerId()).exec();
        }
    }

    @Test
    void uneAnnoncePublieePendantUnePanneDeKafkaEstDelivreeASonRetour() {
        String serveurs = String.join(",", connexionKafka.getBootstrapServers());
        try (ConsommateurEspion consommateur = new ConsommateurEspion(serveurs)) {
            double echecsAvant = metriques.counter("troc.outbox.echecs").count();
            DockerClientFactory.instance().client().pauseContainerCmd(conteneurKafka.getContainerId()).exec();

            Instant debut = Instant.now();
            ResponseEntity<String> reponse = new ClientApi(port).post("/api/troc/annonces", Annonces.conforme("FILMS"),
                JetonsSignes.membre("chloe"));

            assertThat(reponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
            assertThat(Duration.between(debut, Instant.now())).as("la requête n'attend pas le broker").isLessThan(Duration.ofSeconds(2));
            String id = json.readTree(reponse.getBody()).get("id").asString();
            await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> assertThat(metriques.get("troc.outbox.en_attente").gauge().value()).isGreaterThanOrEqualTo(1));
            await().atMost(Duration.ofSeconds(40)).untilAsserted(() ->
                assertThat(metriques.counter("troc.outbox.echecs").count()).as("envoi tenté puis échoué").isGreaterThan(echecsAvant));
            assertThat(jdbc.queryForObject("select publie_le is null from outbox_evenement where cle = ?", Boolean.class, id))
                .as("toujours en attente").isTrue();

            DockerClientFactory.instance().client().unpauseContainerCmd(conteneurKafka.getContainerId()).exec();

            assertThat(consommateur.attendre(m -> id.equals(m.key()), Duration.ofSeconds(60))).isPresent();
            await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(metriques.get("troc.outbox.en_attente").gauge().value()).isZero());
        }
    }

    private boolean gele() {
        return Boolean.TRUE.equals(DockerClientFactory.instance().client()
            .inspectContainerCmd(conteneurKafka.getContainerId()).exec().getState().getPaused());
    }
}
