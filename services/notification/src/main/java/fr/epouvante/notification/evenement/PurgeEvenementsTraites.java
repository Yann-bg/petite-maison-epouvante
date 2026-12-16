package fr.epouvante.notification.evenement;

import java.time.Clock;
import java.time.Duration;

import org.springframework.scheduling.annotation.Scheduled;

import fr.epouvante.notification.notification.Notifications;

/**
 * Chaque nuit, oublie les identifiants d'événements plus anciens que la rétention (30 jours). Kafka ne conserve
 * les messages que 7 jours : un événement plus ancien ne peut plus être relu, la mémoire de l'idempotence n'a
 * plus de raison de le garder, et la table reste petite.
 */
public class PurgeEvenementsTraites {

    private final Notifications notifications;
    private final Clock horloge;
    private final Duration retention;

    public PurgeEvenementsTraites(Notifications notifications, Clock horloge, Duration retention) {
        this.notifications = notifications;
        this.horloge = horloge;
        this.retention = retention;
    }

    /** @return le nombre d'identifiants oubliés */
    @Scheduled(cron = "${notification.evenements.purge}")
    public int purger() {
        return notifications.purgerEvenementsTraitesAvant(horloge.instant().minus(retention));
    }
}
