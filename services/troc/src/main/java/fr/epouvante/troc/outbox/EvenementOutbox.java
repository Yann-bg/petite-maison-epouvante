package fr.epouvante.troc.outbox;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Événement en attente de publication (pattern <i>transactional outbox</i>). Il est écrit dans la même
 * transaction que le changement métier : soit les deux sont enregistrés, soit aucun.
 */
@Entity
@Table(name = "outbox_evenement")
public class EvenementOutbox {

    /** Identifiant unique de l'événement, repris dans l'en-tête Kafka {@code id-evenement} (idempotence). */
    @Id
    private UUID id;

    /** Type de l'événement, qui est aussi le nom du topic : {@code annonce.publiee}. */
    @Column(name = "type_evenement", nullable = false, updatable = false, length = 100)
    private String typeEvenement;

    /** Clé Kafka : identifiant de l'entité, pour garantir l'ordre des événements d'une même entité. */
    @Column(nullable = false, updatable = false, length = 100)
    private String cle;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false, columnDefinition = "jsonb")
    private String charge;

    /** En-têtes de propagation W3C (traceparent) de la requête d'origine, en JSON. */
    @Column(name = "contexte_trace", updatable = false, length = 512)
    private String contexteTrace;

    @Column(name = "cree_le", nullable = false, updatable = false)
    private Instant creeLe;

    @Column(name = "publie_le")
    private Instant publieLe;

    /** Réservé à JPA. */
    protected EvenementOutbox() {
    }

    public EvenementOutbox(UUID id, String typeEvenement, String cle, String charge, String contexteTrace, Instant creeLe) {
        this.id = id;
        this.typeEvenement = typeEvenement;
        this.cle = cle;
        this.charge = charge;
        this.contexteTrace = contexteTrace;
        this.creeLe = creeLe;
    }

    void marquerPublie(Instant instant) {
        this.publieLe = instant;
    }

    public UUID getId() {
        return id;
    }

    public String getTypeEvenement() {
        return typeEvenement;
    }

    public String getCle() {
        return cle;
    }

    public String getCharge() {
        return charge;
    }

    public String getContexteTrace() {
        return contexteTrace;
    }

    public Instant getCreeLe() {
        return creeLe;
    }

    public Instant getPublieLe() {
        return publieLe;
    }
}
