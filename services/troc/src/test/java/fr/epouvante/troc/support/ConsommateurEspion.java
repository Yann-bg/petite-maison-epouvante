package fr.epouvante.troc.support;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.function.Predicate;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;

/**
 * Consommateur Kafka indépendant du service : il joue le rôle du service notification et vérifie
 * ce qui a réellement été écrit dans le topic. Chaque instance lit tout le topic depuis le début.
 */
public final class ConsommateurEspion implements AutoCloseable {

    public static final String TOPIC = "annonce.publiee";

    private final KafkaConsumer<String, String> consommateur;
    private final List<ConsumerRecord<String, String>> recus = new ArrayList<>();

    public ConsommateurEspion(String serveurs) {
        creerLeTopic(serveurs);
        consommateur = new KafkaConsumer<>(Map.of(
            ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, serveurs,
            ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
            ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
            ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
            ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class));
        consommateur.subscribe(List.of(TOPIC));
    }

    /** Le topic est déclaré par Strimzi en cluster ; ici il est créé comme le ferait l'opérateur (3 partitions). */
    private static void creerLeTopic(String serveurs) {
        try (Admin admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, serveurs))) {
            admin.createTopics(List.of(new NewTopic(TOPIC, 3, (short) 1))).all().get();
        } catch (ExecutionException e) {
            if (!(e.getCause() instanceof TopicExistsException)) {
                throw new IllegalStateException(e);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Attend un message satisfaisant le critère ; vide si aucun n'arrive dans le délai. */
    public Optional<ConsumerRecord<String, String>> attendre(Predicate<ConsumerRecord<String, String>> critere, Duration delai) {
        Instant limite = Instant.now().plus(delai);
        do {
            Optional<ConsumerRecord<String, String>> trouve = recus.stream().filter(critere).findFirst();
            if (trouve.isPresent()) {
                return trouve;
            }
            consommateur.poll(Duration.ofMillis(200)).forEach(recus::add);
        } while (Instant.now().isBefore(limite));
        return recus.stream().filter(critere).findFirst();
    }

    /** Tous les messages lus jusqu'ici et pendant le délai, qui satisfont le critère. */
    public List<ConsumerRecord<String, String>> tous(Predicate<ConsumerRecord<String, String>> critere, Duration delai) {
        Instant limite = Instant.now().plus(delai);
        while (Instant.now().isBefore(limite)) {
            consommateur.poll(Duration.ofMillis(200)).forEach(recus::add);
        }
        return recus.stream().filter(critere).toList();
    }

    public static String enTete(ConsumerRecord<String, String> message, String nom) {
        Header enTete = message.headers().lastHeader(nom);
        return enTete == null ? null : new String(enTete.value(), StandardCharsets.UTF_8);
    }

    @Override
    public void close() {
        consommateur.close();
    }
}
