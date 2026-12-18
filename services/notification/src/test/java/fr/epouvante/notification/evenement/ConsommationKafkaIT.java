package fr.epouvante.notification.evenement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;

import fr.epouvante.notification.interet.Categorie;
import fr.epouvante.notification.interet.CentresInteret;
import fr.epouvante.notification.support.Evenements;
import fr.epouvante.notification.support.Evenements.Publication;
import fr.epouvante.notification.support.IntegrationBase;
import io.micrometer.core.instrument.MeterRegistry;

/**
 * Consommation réelle de {@code annonce.publiee} (Kafka et PostgreSQL dans Docker) : contenu des notifications,
 * message empoisonné écarté sans bloquer la partition, erreur passagère réessayée sans perte (ENF-05).
 */
class ConsommationKafkaIT extends IntegrationBase {

    private static final Duration DELAI = Duration.ofSeconds(20);

    @Autowired
    private KafkaConnectionDetails kafka;

    @Autowired
    private CentresInteret centresInteret;

    @Autowired
    private MeterRegistry metriques;

    private Evenements evenements;

    @BeforeEach
    void preparer() {
        evenements = new Evenements(String.join(",", kafka.getBootstrapServers()));
        centresInteret.remplacer("alice", EnumSet.of(Categorie.FIGURINES));
        centresInteret.remplacer("bruno", EnumSet.of(Categorie.FILMS));
        centresInteret.remplacer("chloe", EnumSet.of(Categorie.FIGURINES, Categorie.FILMS));
    }

    @AfterEach
    void fermer() {
        evenements.close();
    }

    private void attendreLeTraitement(UUID idEvenement) {
        await().atMost(DELAI).until(() -> jdbc.queryForObject(
            "select count(*) from evenement_traite where id_evenement = ?", Integer.class, idEvenement) == 1);
    }

    private List<Map<String, Object>> notificationsDe(String membre) {
        return jdbc.queryForList("select * from notification where destinataire = ?", membre);
    }

    /**
     * En cluster, le KafkaUser du service n'a le droit de lire que dans le groupe « notification »
     * (k8s/app/base/kafka.yaml). Un autre nom de groupe y serait refusé (GroupAuthorizationException) : défaut
     * constaté au premier déploiement, l'identifiant de l'écouteur remplaçait le groupe de la configuration.
     */
    @Test
    void leConsommateurLitDansLeGroupeNotification() {
        try (Admin admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG,
            String.join(",", kafka.getBootstrapServers())))) {
            await().atMost(DELAI).ignoreExceptions().untilAsserted(() -> assertThat(admin.describeConsumerGroups(List.of("notification"))
                .all().get().get("notification").members()).isNotEmpty());
        }
    }

    @Test
    void chaqueMembreInteresseRecoitUneNotificationFideleALEvenement() {
        Publication publication = evenements.publier("chloe", "FIGURINES", "Figurine Orc édition festival");

        attendreLeTraitement(publication.idEvenement());

        assertThat(notificationsDe("alice")).singleElement().satisfies(notification -> {
            assertThat(notification.get("titre")).isEqualTo("Figurine Orc édition festival");
            assertThat(notification.get("categorie")).isEqualTo("FIGURINES");
            assertThat(notification.get("id_annonce")).isEqualTo(publication.idAnnonce());
            assertThat(notification.get("id_evenement")).isEqualTo(publication.idEvenement());
            assertThat(((Timestamp) notification.get("creee_le")).toInstant()).isEqualTo(publication.survenuLe());
            assertThat(notification.get("lue_le")).isNull();
        });
        assertThat(notificationsDe("bruno")).isEmpty();
        assertThat(notificationsDe("chloe")).as("l'auteur n'est pas notifié").isEmpty();
        assertThat(metriques.find("kafka.consumer.fetch.manager.records.lag.max").meters())
            .as("retard du groupe exposé à Prometheus").isNotEmpty();
    }

    @Test
    void unMessageHorsContratPartAuRebutSansBloquerLaPartition() {
        double rejetesAvant = metriques.counter("notification.evenements.recus", "resultat", "rejete").count();
        // Même clé : même partition. Le message valide est derrière le message empoisonné.
        String cle = UUID.randomUUID().toString();
        evenements.envoyerBrut(cle, null, "pas du JSON");
        Publication suivante = Publication.de("chloe", "FIGURINES", "Affiche Nosferatu 1922");
        evenements.envoyerBrut(cle, suivante.idEvenement().toString(), suivante.json());

        attendreLeTraitement(suivante.idEvenement());
        assertThat(notificationsDe("alice")).hasSize(1);

        List<ConsumerRecord<String, String>> rebut = evenements.lireLeRebut(Duration.ofSeconds(3));
        assertThat(rebut).anySatisfy(message -> {
            assertThat(message.key()).isEqualTo(cle);
            assertThat(message.value()).isEqualTo("pas du JSON");
            assertThat(new String(message.headers().lastHeader("kafka_dlt-original-topic").value(),
                StandardCharsets.UTF_8)).isEqualTo(Evenements.TOPIC);
        });
        assertThat(metriques.counter("notification.evenements.recus", "resultat", "rejete").count())
            .isGreaterThan(rejetesAvant);
    }

    @Test
    void uneErreurPassagereEstReessayeeJusquAuRetablissementSansPerte() {
        double echecsAvant = metriques.counter("notification.evenements.echecs").count();
        // Panne simulée de la base : la table de l'idempotence disparaît le temps du test
        jdbc.execute("alter table evenement_traite rename to evenement_traite_indisponible");
        Publication publication;
        try {
            publication = evenements.publier("chloe", "FIGURINES", "Figurine Orc édition festival");
            // Chaque essai échoué est compté : une alerte Prometheus peut signaler la panne
            await().atMost(DELAI).until(() -> metriques.counter("notification.evenements.echecs").count() >= echecsAvant + 3);
            assertThat(notificationsDe("alice")).as("rien n'est créé pendant la panne").isEmpty();
        } finally {
            jdbc.execute("alter table evenement_traite_indisponible rename to evenement_traite");
        }

        attendreLeTraitement(publication.idEvenement());
        assertThat(notificationsDe("alice")).hasSize(1);
        assertThat(evenements.lireLeRebut(Duration.ofSeconds(2)))
            .as("une erreur passagère n'envoie jamais au rebut")
            .noneMatch(message -> message.value().contains(publication.idEvenement().toString()));
    }
}
