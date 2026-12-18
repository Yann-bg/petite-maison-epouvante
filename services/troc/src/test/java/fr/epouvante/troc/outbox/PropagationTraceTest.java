package fr.epouvante.troc.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import tools.jackson.databind.json.JsonMapper;

/**
 * La publication par l'outbox est asynchrone : sans précaution, la trace de la requête HTTP s'arrêterait à
 * l'écriture en base. Le contexte W3C est donc conservé avec l'événement puis restauré au moment de l'envoi
 * (exigence ENF-09 : chaque requête est traçable de bout en bout, jusqu'au service notification).
 */
class PropagationTraceTest {

    private final Tracer tracer = mock(Tracer.class);
    private final Propagator propagateur = mock(Propagator.class);
    private final PropagationTrace propagation = new PropagationTrace(tracer, propagateur, JsonMapper.builder().build());

    @Test
    void captureLeContexteDeLaTraceCourante() {
        Span span = mock(Span.class);
        when(tracer.currentSpan()).thenReturn(span);
        when(span.context()).thenReturn(mock(TraceContext.class));
        doAnswer(invocation -> {
            Propagator.Setter<Map<String, String>> setter = invocation.getArgument(2);
            setter.set(invocation.getArgument(1), "traceparent", "00-abc-def-01");
            return null;
        }).when(propagateur).inject(any(), any(), any());

        assertThat(propagation.capturer()).isEqualTo("{\"traceparent\":\"00-abc-def-01\"}");
    }

    @Test
    void neCaptureRienHorsDUneTrace() {
        assertThat(propagation.capturer()).isNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void demarreUnSpanEnfantDuContexteConserve() {
        Span.Builder constructeur = mock(Span.Builder.class);
        Span span = mock(Span.class);
        when(propagateur.extract(any(), any())).thenReturn(constructeur);
        when(constructeur.name("outbox annonce.publiee")).thenReturn(constructeur);
        when(constructeur.kind(Span.Kind.PRODUCER)).thenReturn(constructeur);
        when(constructeur.start()).thenReturn(span);

        assertThat(propagation.demarrer("{\"traceparent\":\"00-abc-def-01\"}", "outbox annonce.publiee")).isSameAs(span);

        ArgumentCaptor<Map<String, String>> porteur = ArgumentCaptor.forClass(Map.class);
        org.mockito.Mockito.verify(propagateur).extract(porteur.capture(), any());
        assertThat(porteur.getValue()).containsEntry("traceparent", "00-abc-def-01");
    }

    @Test
    @SuppressWarnings("unchecked")
    void demarreUnSpanRacineSansContexteConserve() {
        Span.Builder constructeur = mock(Span.Builder.class, org.mockito.Mockito.RETURNS_SELF);
        when(propagateur.extract(eq(Map.of()), any())).thenReturn(constructeur);

        propagation.demarrer(null, "outbox annonce.publiee");

        org.mockito.Mockito.verify(propagateur).extract(eq(Map.of()), any());
    }

    @Test
    void injecteLeContexteDuSpanDansLesEnTetesDuMessage() {
        Span span = mock(Span.class);
        TraceContext contexte = mock(TraceContext.class);
        when(span.context()).thenReturn(contexte);
        doAnswer(invocation -> {
            Propagator.Setter<Object> setter = invocation.getArgument(2);
            setter.set(invocation.getArgument(1), "traceparent", "00-abc-123-01");
            return null;
        }).when(propagateur).inject(eq(contexte), any(), any());
        Map<String, String> enTetes = new java.util.HashMap<>();

        propagation.injecter(span, enTetes::put);

        assertThat(enTetes).containsEntry("traceparent", "00-abc-123-01");
    }
}
