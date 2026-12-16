package fr.epouvante.notification.support;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;

/**
 * Joue le rôle du service troc : publie des messages {@code annonce.publiee} conformes au contrat version 1
 * (topic, clé = identifiant de l'annonce, en-têtes {@code id-evenement} et {@code type-evenement}, corps JSON).
 * Permet aussi d'envoyer un message hors contrat et de lire le topic de rebut.
 */
public final class Evenements implements AutoCloseable {

    public static final String TOPIC = "annonce.publiee";
    public static final String REBUT = "annonce.publiee.dlt";

    private final String serveurs;
    private final KafkaProducer<String, String> producteur;

    public Evenements(String serveurs) {
        this.serveurs = serveurs;
        this.producteur = new KafkaProducer<>(Map.of(
            ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, serveurs,
            ProducerConfig.ACKS_CONFIG, "all",
            ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
            ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class));
    }

    /** Un événement de publication d'annonce, tel que le relais de l'outbox du troc l'écrit. */
    public record Publication(UUID idEvenement, UUID idAnnonce, String titre, String categorie, String auteur,
        Instant survenuLe) {

        public static Publication de(String auteur, String categorie, String titre) {
            return new Publication(UUID.randomUUID(), UUID.randomUUID(), titre, categorie, auteur,
                Instant.now().truncatedTo(ChronoUnit.MILLIS));
        }

        public String json() {
            return """
                {"idEvenement":"%s","version":1,"survenuLe":"%s","idAnnonce":"%s","titre":"%s","categorie":"%s",\
                "typeAnnonce":"DON","auteur":"%s"}""".formatted(idEvenement, survenuLe, idAnnonce, titre, categorie, auteur);
        }
    }

    public Publication publier(String auteur, String categorie, String titre) {
        Publication publication = Publication.de(auteur, categorie, titre);
        envoyer(publication);
        return publication;
    }

    public void envoyer(Publication publication) {
        envoyerBrut(publication.idAnnonce().toString(), publication.idEvenement().toString(), publication.json());
    }

    /** Message quelconque, éventuellement hors contrat ; l'en-tête id-evenement est omis s'il est {@code null}. */
    public void envoyerBrut(String cle, String idEvenement, String valeur) {
        ProducerRecord<String, String> message = new ProducerRecord<>(TOPIC, cle, valeur);
        if (idEvenement != null) {
            message.headers().add("id-evenement", idEvenement.getBytes(StandardCharsets.UTF_8));
        }
        message.headers().add("type-evenement", TOPIC.getBytes(StandardCharsets.UTF_8));
        try {
            producteur.send(message).get(10, TimeUnit.SECONDS);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Tous les messages du topic de rebut lus pendant le délai, depuis le début du topic. */
    public List<ConsumerRecord<String, String>> lireLeRebut(Duration delai) {
        try (KafkaConsumer<String, String> consommateur = new KafkaConsumer<>(Map.of(
            ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, serveurs,
            ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
            ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
            ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
            ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            consommateur.subscribe(List.of(REBUT));
            List<ConsumerRecord<String, String>> recus = new ArrayList<>();
            Instant limite = Instant.now().plus(delai);
            while (Instant.now().isBefore(limite)) {
                consommateur.poll(Duration.ofMillis(200)).forEach(recus::add);
            }
            return recus;
        }
    }

    @Override
    public void close() {
        producteur.close();
    }
}
