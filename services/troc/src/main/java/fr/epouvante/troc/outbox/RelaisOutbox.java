package fr.epouvante.troc.outbox;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionOperations;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;

/**
 * Relais de l'outbox : publie dans Kafka les événements en attente, puis les marque comme publiés.
 *
 * <ul>
 *   <li><b>Au moins une fois.</b> Un événement n'est marqué publié qu'après l'accusé de réception de Kafka
 *       ({@code acks=all} : écrit sur au moins 2 répliques). Si le service s'arrête entre l'envoi et le
 *       marquage, l'événement sera renvoyé : le consommateur l'ignore grâce à son identifiant (idempotence).</li>
 *   <li><b>Ordre préservé.</b> Au premier échec, le lot s'arrête ; les événements suivants attendent le
 *       prochain passage plutôt que de doubler un événement plus ancien.</li>
 *   <li><b>Plusieurs réplicas.</b> Chaque lot est verrouillé avec {@code FOR UPDATE SKIP LOCKED} :
 *       deux instances ne publient jamais le même lot en même temps.</li>
 * </ul>
 */
public class RelaisOutbox {

    private static final Logger LOG = LoggerFactory.getLogger(RelaisOutbox.class);

    /**
     * @param tailleLot  nombre maximal d'événements publiés par passage
     * @param delaiEnvoi attente maximale de l'accusé de réception de Kafka
     * @param retention  durée de conservation des événements publiés (audit, rejeu manuel)
     */
    public record Reglages(int tailleLot, Duration delaiEnvoi, Duration retention) {
    }

    private final OutboxRepository depot;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionOperations transactions;
    private final PropagationTrace propagation;
    private final Clock horloge;
    private final Reglages reglages;
    private final Counter publies;
    private final Counter echecs;

    public RelaisOutbox(OutboxRepository depot, KafkaTemplate<String, String> kafka, TransactionOperations transactions,
        PropagationTrace propagation, MeterRegistry metriques, Clock horloge, Reglages reglages) {
        this.depot = depot;
        this.kafka = kafka;
        this.transactions = transactions;
        this.propagation = propagation;
        this.horloge = horloge;
        this.reglages = reglages;
        this.publies = Counter.builder("troc.outbox.publies")
            .description("Événements publiés dans Kafka par le relais de l'outbox").register(metriques);
        this.echecs = Counter.builder("troc.outbox.echecs")
            .description("Échecs de publication (l'événement reste en attente et sera renvoyé)").register(metriques);
        Gauge.builder("troc.outbox.en_attente", depot, OutboxRepository::countByPublieLeIsNull)
            .description("Événements en attente de publication : une valeur qui croît signale un broker indisponible")
            .register(metriques);
    }

    /** @return le nombre d'événements publiés lors de ce passage */
    @Scheduled(fixedDelayString = "${troc.outbox.intervalle}")
    public int publierEnAttente() {
        Integer nombre = transactions.execute(statut -> publierLot(depot.verrouillerEnAttente(reglages.tailleLot())));
        return nombre == null ? 0 : nombre;
    }

    /** @return le nombre d'événements publiés supprimés */
    @Scheduled(cron = "${troc.outbox.purge}")
    public int purger() {
        Integer nombre = transactions.execute(statut -> depot.purgerPubliesAvant(horloge.instant().minus(reglages.retention())));
        return nombre == null ? 0 : nombre;
    }

    private int publierLot(List<EvenementOutbox> lot) {
        int nombre = 0;
        for (EvenementOutbox evenement : lot) {
            if (!publier(evenement)) {
                break;
            }
            evenement.marquerPublie(horloge.instant());
            publies.increment();
            nombre++;
        }
        return nombre;
    }

    private boolean publier(EvenementOutbox evenement) {
        Span span = propagation.demarrer(evenement.getContexteTrace(), "outbox " + evenement.getTypeEvenement());
        try (Tracer.SpanInScope portee = propagation.activer(span)) {
            ProducerRecord<String, String> message =
                new ProducerRecord<>(evenement.getTypeEvenement(), evenement.getCle(), evenement.getCharge());
            message.headers().add("id-evenement", evenement.getId().toString().getBytes(StandardCharsets.UTF_8));
            message.headers().add("type-evenement", evenement.getTypeEvenement().getBytes(StandardCharsets.UTF_8));
            propagation.injecter(span, (nom, valeur) -> message.headers().add(nom, valeur.getBytes(StandardCharsets.UTF_8)));
            kafka.send(message).get(reglages.delaiEnvoi().toMillis(), TimeUnit.MILLISECONDS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return echec(evenement, span, e);
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            return echec(evenement, span, e);
        } finally {
            span.end();
        }
    }

    private boolean echec(EvenementOutbox evenement, Span span, Exception cause) {
        echecs.increment();
        span.error(cause);
        LOG.warn("Publication de l'événement {} ({}) reportée au prochain passage : {}",
            evenement.getId(), evenement.getTypeEvenement(), cause.toString());
        return false;
    }
}
