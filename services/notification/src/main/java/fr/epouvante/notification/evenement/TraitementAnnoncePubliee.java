package fr.epouvante.notification.evenement;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fr.epouvante.notification.notification.Notifications;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/**
 * Consommateur idempotent (ADR 003). Le relais du troc garantit « au moins une fois » : un même événement peut
 * arriver deux fois. La réservation de son identifiant et la création des notifications se font dans la
 * <b>même transaction</b> : soit les deux sont enregistrées, soit aucune (et le message sera relu, l'offset
 * Kafka n'étant validé qu'après la transaction).
 */
@Service
public class TraitementAnnoncePubliee {

    private final Notifications notifications;
    private final Clock horloge;
    private final Counter traites;
    private final Counter doublons;
    private final Counter creees;

    public TraitementAnnoncePubliee(Notifications notifications, MeterRegistry metriques, Clock horloge) {
        this.notifications = notifications;
        this.horloge = horloge;
        this.traites = Counter.builder("notification.evenements.recus").tag("resultat", "traite")
            .description("Événements annonce.publiee reçus").register(metriques);
        this.doublons = Counter.builder("notification.evenements.recus").tag("resultat", "doublon")
            .description("Événements annonce.publiee reçus").register(metriques);
        this.creees = Counter.builder("notification.notifications.creees")
            .description("Notifications créées").register(metriques);
    }

    /** @return le nombre de notifications créées (0 pour un doublon) */
    @Transactional
    public int traiter(EvenementAnnoncePubliee evenement) {
        if (!notifications.reserverEvenement(evenement.idEvenement(), horloge.instant())) {
            doublons.increment();
            return 0;
        }
        int nombre = notifications.creerPourLesInteresses(evenement);
        traites.increment();
        creees.increment(nombre);
        return nombre;
    }
}
