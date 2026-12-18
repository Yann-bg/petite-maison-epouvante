package fr.epouvante.troc.outbox;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Relie la publication asynchrone d'un événement à la requête qui l'a produit (ENF-09).
 *
 * <p>À l'écriture dans l'outbox, le contexte de trace courant (en-têtes W3C {@code traceparent},
 * {@code tracestate}) est conservé avec l'événement. Au moment de l'envoi vers Kafka, le relais démarre
 * un span enfant de ce contexte : Grafana Tempo affiche alors une seule trace, de la requête HTTP
 * jusqu'au traitement par le service notification.
 */
public class PropagationTrace {

    private static final TypeReference<Map<String, String>> EN_TETES = new TypeReference<>() {
    };

    private final Tracer tracer;
    private final Propagator propagateur;
    private final JsonMapper json;

    public PropagationTrace(Tracer tracer, Propagator propagateur, JsonMapper json) {
        this.tracer = tracer;
        this.propagateur = propagateur;
        this.json = json;
    }

    /** @return les en-têtes de propagation de la trace courante en JSON, ou {@code null} hors d'une trace */
    public String capturer() {
        Span courant = tracer.currentSpan();
        if (courant == null) {
            return null;
        }
        Map<String, String> enTetes = new LinkedHashMap<>();
        propagateur.inject(courant.context(), enTetes, Map::put);
        return enTetes.isEmpty() ? null : json.writeValueAsString(enTetes);
    }

    /** Démarre un span producteur, enfant du contexte conservé (ou racine si aucun contexte). */
    public Span demarrer(String contexte, String nom) {
        Map<String, String> enTetes = contexte == null ? Map.of() : json.readValue(contexte, EN_TETES);
        return propagateur.extract(enTetes, Map::get).name(nom).kind(Span.Kind.PRODUCER).start();
    }

    /**
     * Écrit le contexte du span dans les en-têtes du message Kafka ({@code traceparent}) : le consommateur
     * poursuit la même trace. Fait à la main plutôt que par l'observation de {@code KafkaTemplate}, qui
     * interroge le cluster par un client d'administration (droits Kafka supplémentaires, attente de 30 s
     * pendant une panne du broker).
     */
    public void injecter(Span span, BiConsumer<String, String> enTete) {
        propagateur.inject(span.context(), enTete, BiConsumer::accept);
    }

    public Tracer.SpanInScope activer(Span span) {
        return tracer.withSpan(span);
    }
}
