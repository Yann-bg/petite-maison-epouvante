package fr.epouvante.troc.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionOperations;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import tools.jackson.databind.json.JsonMapper;

/** Relais de l'outbox : publication dans Kafka des événements en attente, au moins une fois et dans l'ordre. */
class RelaisOutboxTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-15T10:00:00Z");

    private final OutboxRepository depot = mock(OutboxRepository.class);
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final SimpleMeterRegistry metriques = new SimpleMeterRegistry();
    private final RelaisOutbox relais = new RelaisOutbox(depot, kafka, TransactionOperations.withoutTransaction(),
        new PropagationTrace(Tracer.NOOP, Propagator.NOOP, JsonMapper.builder().build()), metriques, Clock.fixed(MAINTENANT, ZoneOffset.UTC),
        new RelaisOutbox.Reglages(100, Duration.ofSeconds(5), Duration.ofDays(7)));

    private static EvenementOutbox evenement(String cle) {
        return new EvenementOutbox(UUID.randomUUID(), "annonce.publiee", cle, "{\"cle\":\"" + cle + "\"}", null,
            MAINTENANT.minusSeconds(1));
    }

    @Test
    void publieChaqueEvenementSurLeTopicDeSonTypeAvecSaCleEtSonIdentifiant() {
        EvenementOutbox evenement = evenement("annonce-1");
        when(depot.verrouillerEnAttente(100)).thenReturn(List.of(evenement));
        when(kafka.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

        assertThat(relais.publierEnAttente()).isEqualTo(1);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<ProducerRecord<String, String>> envoi = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafka).send(envoi.capture());
        ProducerRecord<String, String> message = envoi.getValue();
        assertThat(message.topic()).isEqualTo("annonce.publiee");
        assertThat(message.key()).isEqualTo("annonce-1");
        assertThat(message.value()).isEqualTo("{\"cle\":\"annonce-1\"}");
        assertThat(new String(message.headers().lastHeader("id-evenement").value(), StandardCharsets.UTF_8))
            .isEqualTo(evenement.getId().toString());
        assertThat(evenement.getPublieLe()).isEqualTo(MAINTENANT);
        assertThat(metriques.counter("troc.outbox.publies").count()).isEqualTo(1);
    }

    @Test
    void sArreteAuPremierEchecSansMarquerLesEvenementsNonPublies() {
        EvenementOutbox premier = evenement("annonce-1");
        EvenementOutbox deuxieme = evenement("annonce-2");
        EvenementOutbox troisieme = evenement("annonce-3");
        when(depot.verrouillerEnAttente(100)).thenReturn(List.of(premier, deuxieme, troisieme));
        when(kafka.send(any(ProducerRecord.class)))
            .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)))
            .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker indisponible")));

        assertThat(relais.publierEnAttente()).isEqualTo(1);

        assertThat(premier.getPublieLe()).isEqualTo(MAINTENANT);
        assertThat(deuxieme.getPublieLe()).isNull();   // sera relu au prochain passage : aucune perte
        assertThat(troisieme.getPublieLe()).isNull();  // l'ordre de publication est préservé
        assertThat(metriques.counter("troc.outbox.echecs").count()).isEqualTo(1);
    }

    @Test
    void neFaitRienQuandAucunEvenementNAttend() {
        when(depot.verrouillerEnAttente(anyInt())).thenReturn(List.of());

        assertThat(relais.publierEnAttente()).isZero();
        verify(kafka, never()).send(any(ProducerRecord.class));
    }

    @Test
    void purgeLesEvenementsPubliesPlusAnciensQueLaRetention() {
        when(depot.purgerPubliesAvant(MAINTENANT.minus(Duration.ofDays(7)))).thenReturn(3);

        assertThat(relais.purger()).isEqualTo(3);
    }

    @Test
    void exposeLeNombreDEvenementsEnAttente() {
        when(depot.countByPublieLeIsNull()).thenReturn(4L);

        assertThat(metriques.get("troc.outbox.en_attente").gauge().value()).isEqualTo(4.0);
    }
}
