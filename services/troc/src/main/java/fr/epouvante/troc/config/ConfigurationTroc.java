package fr.epouvante.troc.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.LoggingProducerListener;
import org.springframework.transaction.support.TransactionTemplate;

import fr.epouvante.troc.annonce.moderation.ModerationAutomatique;
import fr.epouvante.troc.outbox.OutboxRepository;
import fr.epouvante.troc.outbox.PropagationTrace;
import fr.epouvante.troc.outbox.RelaisOutbox;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import tools.jackson.databind.json.JsonMapper;

/** Assemblage des composants métier à partir de la configuration. */
@Configuration(proxyBeanMethods = false)
public class ConfigurationTroc {

    /** Horloge injectée : les tests fixent l'instant au lieu de dépendre de l'heure réelle. */
    @Bean
    Clock horloge() {
        return Clock.systemUTC();
    }

    /**
     * Journal des échecs d'envoi Kafka sans le contenu des messages : un événement contient l'identifiant
     * de l'auteur, qui n'a rien à faire dans les journaux (minimisation des données, RGPD).
     * La clé (identifiant de l'annonce) et l'erreur restent journalisées.
     */
    @Bean
    LoggingProducerListener<Object, Object> journalProducteurKafka() {
        LoggingProducerListener<Object, Object> journal = new LoggingProducerListener<>();
        journal.setIncludeContents(false);
        return journal;
    }

    @Bean
    ModerationAutomatique moderationAutomatique(ProprietesTroc proprietes) {
        return new ModerationAutomatique(proprietes.moderation().termesSensibles());
    }

    @Bean
    PropagationTrace propagationTrace(Tracer tracer, Propagator propagateur, JsonMapper json) {
        return new PropagationTrace(tracer, propagateur, json);
    }

    @Bean
    RelaisOutbox relaisOutbox(OutboxRepository depot, KafkaTemplate<String, String> kafka, TransactionTemplate transactions,
        PropagationTrace propagation, MeterRegistry metriques, Clock horloge, ProprietesTroc proprietes) {
        ProprietesTroc.Outbox outbox = proprietes.outbox();
        return new RelaisOutbox(depot, kafka, transactions, propagation, metriques, horloge,
            new RelaisOutbox.Reglages(outbox.tailleLot(), outbox.delaiEnvoi(), outbox.retention()));
    }
}
