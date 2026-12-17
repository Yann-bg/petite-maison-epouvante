package fr.epouvante.notification.evenement;

import java.nio.charset.StandardCharsets;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;

/**
 * Consomme {@code annonce.publiee} (groupe {@code notification}, lecture depuis le début du topic pour un
 * groupe nouveau : {@code auto.offset.reset=earliest}). L'offset n'est validé qu'après le traitement, message
 * par message : un arrêt du service entre la réception et la fin du traitement fait relire le message, que
 * l'idempotence rend sans effet.
 *
 * <p>Erreurs : un message hors contrat ({@link EvenementInvalideException}) part dans le topic de rebut sans
 * nouvel essai ; une erreur passagère (base indisponible) est réessayée sans limite, avec un délai croissant,
 * sans jamais sauter le message (voir {@code ConfigurationKafka}).
 */
@Component
public class ConsommateurAnnonces {

    static final String ID_ECOUTEUR = "annonces-publiees";

    private static final Propagator.Getter<Headers> EN_TETES = ConsommateurAnnonces::enTete;

    private final LecteurEvenement lecteur;
    private final TraitementAnnoncePubliee traitement;
    private final Tracer tracer;
    private final Propagator propagateur;

    public ConsommateurAnnonces(LecteurEvenement lecteur, TraitementAnnoncePubliee traitement, Tracer tracer,
        Propagator propagateur) {
        this.lecteur = lecteur;
        this.traitement = traitement;
        this.tracer = tracer;
        this.propagateur = propagateur;
    }

    // idIsGroup = false : l'identifiant nomme l'écouteur seulement ; le groupe reste spring.kafka.consumer.group-id
    // (« notification »), le seul que le KafkaUser du service a le droit d'utiliser en cluster.
    @KafkaListener(id = ID_ECOUTEUR, idIsGroup = false, topics = EvenementAnnoncePubliee.TYPE)
    public void recevoir(ConsumerRecord<String, String> message) {
        // Span enfant du contexte écrit par le relais du troc : la trace continue d'un service à l'autre.
        // Fait à la main, comme côté producteur : l'observation automatique du conteneur Kafka interroge le
        // cluster par un client d'administration (droit Kafka supplémentaire).
        Span span = propagateur.extract(message.headers(), EN_TETES)
            .name(EvenementAnnoncePubliee.TYPE + " process")
            .kind(Span.Kind.CONSUMER)
            .tag("messaging.system", "kafka")
            .tag("messaging.destination.name", message.topic())
            .tag("messaging.kafka.partition", String.valueOf(message.partition()))
            .tag("messaging.kafka.offset", String.valueOf(message.offset()))
            .start();
        try (Tracer.SpanInScope _ = tracer.withSpan(span)) {
            traitement.traiter(lecteur.lire(enTete(message.headers(), "id-evenement"), message.value()));
        } catch (RuntimeException erreur) {
            span.error(erreur);
            throw erreur;
        } finally {
            span.end();
        }
    }

    private static String enTete(Headers enTetes, String nom) {
        Header enTete = enTetes.lastHeader(nom);
        return enTete == null || enTete.value() == null ? null : new String(enTete.value(), StandardCharsets.UTF_8);
    }
}
