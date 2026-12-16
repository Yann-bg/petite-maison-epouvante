package fr.epouvante.notification.config;

import java.time.Clock;
import java.util.List;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.LoggingProducerListener;
import org.springframework.util.backoff.ExponentialBackOff;

import fr.epouvante.notification.evenement.EvenementInvalideException;
import fr.epouvante.notification.evenement.PurgeEvenementsTraites;
import fr.epouvante.notification.notification.Notifications;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** Assemblage des composants à partir de la configuration. */
@Configuration(proxyBeanMethods = false)
public class ConfigurationNotification {

    /** Suffixe du topic de rebut : {@code annonce.publiee} → {@code annonce.publiee.dlt}. */
    public static final String SUFFIXE_REBUT = ".dlt";

    /** Erreurs qu'un nouvel essai ne corrigera pas : message hors contrat, contrainte de la base violée. */
    private static final List<Class<? extends Exception>> DEFINITIVES =
        List.of(EvenementInvalideException.class, DataIntegrityViolationException.class);

    private static final Logger LOG = LoggerFactory.getLogger(ConfigurationNotification.class);

    /** Horloge injectée : les tests fixent l'instant au lieu de dépendre de l'heure réelle. */
    @Bean
    Clock horloge() {
        return Clock.systemUTC();
    }

    /** Journal des échecs d'envoi Kafka sans le contenu des messages (identifiant de l'auteur, RGPD). */
    @Bean
    LoggingProducerListener<Object, Object> journalProducteurKafka() {
        LoggingProducerListener<Object, Object> journal = new LoggingProducerListener<>();
        journal.setIncludeContents(false);
        return journal;
    }

    /**
     * Politique d'erreur du consommateur, reprise par Spring Boot pour tous les écouteurs :
     * <ul>
     * <li><b>erreur définitive</b> (message hors contrat, contrainte de la base violée) : aucun nouvel essai,
     * le message est copié tel quel dans {@code annonce.publiee.dlt} avec la cause en en-tête, puis la
     * partition continue. Un message empoisonné ne bloque pas les suivants ;</li>
     * <li><b>erreur passagère</b> (base indisponible...) : nouvel essai sans limite, délai doublé jusqu'au
     * plafond. Le message reste en tête de sa partition : rien n'est perdu ni sauté (ENF-05).</li>
     * </ul>
     * Si l'écriture dans le topic de rebut échoue elle-même, l'offset n'est pas validé : le message sera relu.
     */
    @Bean
    DefaultErrorHandler gestionErreursConsommation(KafkaTemplate<Object, Object> kafka, MeterRegistry metriques,
        ProprietesNotification proprietes) {
        DeadLetterPublishingRecoverer rebut = new DeadLetterPublishingRecoverer(kafka,
            (message, erreur) -> new TopicPartition(message.topic() + SUFFIXE_REBUT, -1));
        Counter rejetes = Counter.builder("notification.evenements.recus").tag("resultat", "rejete")
            .description("Événements annonce.publiee reçus").register(metriques);

        ExponentialBackOff delais = new ExponentialBackOff(proprietes.consommation().delaiInitial().toMillis(), 2.0);
        delais.setMaxInterval(proprietes.consommation().delaiMax().toMillis());

        DefaultErrorHandler gestion = new DefaultErrorHandler((ConsumerRecord<?, ?> message, Exception erreur) -> {
            // Ni la valeur ni la clé dans le journal : position du message et motif suffisent à le retrouver
            LOG.warn("Message {}-{}@{} rejeté vers {}{} : {}", message.topic(), message.partition(), message.offset(),
                message.topic(), SUFFIXE_REBUT, motif(erreur));
            rebut.accept(message, erreur);
            rejetes.increment();
        }, delais);
        DEFINITIVES.forEach(gestion::addNotRetryableExceptions);
        // Sans cet écouteur, les nouveaux essais sont silencieux : une base en panne ne laisserait aucune trace.
        // Le compteur alimente l'alerte Prometheus « consommation bloquée ».
        Counter echecs = Counter.builder("notification.evenements.echecs")
            .description("Essais de traitement échoués sur erreur passagère (le message sera réessayé)")
            .register(metriques);
        gestion.setRetryListeners((message, erreur, essai) -> {
            if (definitive(erreur)) {
                return; // pas de nouvel essai : le rejet est journalisé et compté par le récupérateur
            }
            echecs.increment();
            LOG.warn("Message {}-{}@{} : essai {} échoué ({}), nouvel essai à venir", message.topic(),
                message.partition(), message.offset(), essai, motif(erreur));
        });
        return gestion;
    }

    @Bean
    PurgeEvenementsTraites purgeEvenementsTraites(Notifications notifications, Clock horloge,
        ProprietesNotification proprietes) {
        return new PurgeEvenementsTraites(notifications, horloge, proprietes.evenements().retention());
    }

    /** Même classement que le gestionnaire d'erreurs : la cause, à n'importe quel niveau, est définitive. */
    static boolean definitive(Throwable erreur) {
        for (Throwable cause = erreur; cause != null; cause = cause.getCause()) {
            Throwable courante = cause;
            if (DEFINITIVES.stream().anyMatch(type -> type.isInstance(courante))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Motif journalisable d'un rejet : le message d'une {@link EvenementInvalideException}, écrit par ce service
     * sans recopier le contenu ; sinon le seul nom de la classe (un message PostgreSQL recopie les valeurs de
     * la ligne en conflit).
     */
    static String motif(Throwable erreur) {
        Throwable racine = erreur;
        for (Throwable cause = erreur; cause != null; cause = cause.getCause()) {
            if (cause instanceof EvenementInvalideException invalide) {
                return invalide.getMessage();
            }
            racine = cause;
        }
        return racine.getClass().getSimpleName();
    }
}
