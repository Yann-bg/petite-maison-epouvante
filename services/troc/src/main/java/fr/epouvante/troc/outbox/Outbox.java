package fr.epouvante.troc.outbox;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

/**
 * Point d'entrée du pattern <i>transactional outbox</i> pour le code métier.
 *
 * <p>Publier directement dans Kafka depuis la transaction métier exposerait à deux incohérences :
 * annonce enregistrée mais événement perdu (Kafka indisponible), ou événement publié pour une annonce
 * finalement annulée (rollback). L'événement est donc écrit dans la table {@code outbox_evenement}
 * <b>dans la même transaction</b> que l'annonce ; le {@link RelaisOutbox} le publie ensuite.
 */
@Component
public class Outbox {

    private final OutboxRepository depot;
    private final JsonMapper json;
    private final PropagationTrace propagation;
    private final Clock horloge;

    public Outbox(OutboxRepository depot, JsonMapper json, PropagationTrace propagation, Clock horloge) {
        this.depot = depot;
        this.json = json;
        this.propagation = propagation;
        this.horloge = horloge;
    }

    /**
     * Doit être appelée dans une transaction existante : un événement ne peut pas exister sans le
     * changement métier qui l'a produit.
     *
     * @param idEvenement identifiant unique, utilisé par les consommateurs pour ignorer un doublon
     * @param type        type de l'événement, qui est aussi le nom du topic Kafka
     * @param cle         clé Kafka (identifiant de l'entité) : ordre garanti pour une même entité
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enregistrer(UUID idEvenement, String type, String cle, Object evenement) {
        depot.save(new EvenementOutbox(idEvenement, type, cle, json.writeValueAsString(evenement),
            propagation.capturer(), horloge.instant()));
    }
}
