package fr.epouvante.notification.evenement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;

/**
 * Le consommateur poursuit la trace commencée par la requête de publication côté troc (en-tête W3C
 * {@code traceparent}) : Grafana Tempo montre une seule trace, de la requête HTTP à la création des
 * notifications (ENF-09).
 */
class ConsommateurAnnoncesTest {

    private static final String ID = UUID.randomUUID().toString();

    private final LecteurEvenement lecteur = mock(LecteurEvenement.class);
    private final TraitementAnnoncePubliee traitement = mock(TraitementAnnoncePubliee.class);
    private final Tracer tracer = mock(Tracer.class);
    private final Propagator propagateur = mock(Propagator.class);
    private final Span.Builder constructeur = mock(Span.Builder.class);
    private final Span span = mock(Span.class);
    private final Tracer.SpanInScope portee = mock(Tracer.SpanInScope.class);
    private final ConsommateurAnnonces consommateur = new ConsommateurAnnonces(lecteur, traitement, tracer, propagateur);

    private final EvenementAnnoncePubliee evenement = mock(EvenementAnnoncePubliee.class);

    @BeforeEach
    void traces() {
        when(propagateur.extract(any(), any())).thenReturn(constructeur);
        when(constructeur.name(any())).thenReturn(constructeur);
        when(constructeur.kind(any())).thenReturn(constructeur);
        when(constructeur.tag(any(String.class), any(String.class))).thenReturn(constructeur);
        when(constructeur.start()).thenReturn(span);
        when(tracer.withSpan(span)).thenReturn(portee);
    }

    private static ConsumerRecord<String, String> message() {
        ConsumerRecord<String, String> message = new ConsumerRecord<>("annonce.publiee", 2, 41L, "cle", "{}");
        message.headers().add(new RecordHeader("id-evenement", ID.getBytes(StandardCharsets.UTF_8)));
        message.headers().add(new RecordHeader("traceparent", "00-trace-span-01".getBytes(StandardCharsets.UTF_8)));
        return message;
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void poursuitLaTraceDuProducteurPuisTraiteLEvenement() {
        when(lecteur.lire(ID, "{}")).thenReturn(evenement);

        consommateur.recevoir(message());

        ArgumentCaptor<Propagator.Getter> lecteurEnTetes = ArgumentCaptor.forClass(Propagator.Getter.class);
        ArgumentCaptor<Object> porteur = ArgumentCaptor.forClass(Object.class);
        verify(propagateur).extract(porteur.capture(), lecteurEnTetes.capture());
        assertThat(lecteurEnTetes.getValue().get(porteur.getValue(), "traceparent")).isEqualTo("00-trace-span-01");
        assertThat(lecteurEnTetes.getValue().get(porteur.getValue(), "absent")).isNull();
        verify(constructeur).kind(Span.Kind.CONSUMER);

        InOrder ordre = inOrder(tracer, traitement, portee, span);
        ordre.verify(tracer).withSpan(span);
        ordre.verify(traitement).traiter(evenement);
        ordre.verify(portee).close();
        ordre.verify(span).end();
    }

    @Test
    void unMessageInvalideMarqueLaTraceEnErreurEtRemonteLErreur() {
        EvenementInvalideException invalide = new EvenementInvalideException("JSON illisible");
        when(lecteur.lire(ID, "{}")).thenThrow(invalide);

        assertThatThrownBy(() -> consommateur.recevoir(message())).isSameAs(invalide);

        verify(traitement, never()).traiter(any());
        verify(span).error(invalide);
        verify(span).end();
    }

    @Test
    void sansEnTeteLIdentifiantEstLuDansLeCorps() {
        ConsumerRecord<String, String> message = new ConsumerRecord<>("annonce.publiee", 0, 0L, "cle", "{}");
        when(lecteur.lire(null, "{}")).thenReturn(evenement);

        consommateur.recevoir(message);

        verify(traitement).traiter(evenement);
    }
}
