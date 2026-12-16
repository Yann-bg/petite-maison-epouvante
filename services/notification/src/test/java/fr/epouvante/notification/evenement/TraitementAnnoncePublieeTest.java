package fr.epouvante.notification.evenement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import fr.epouvante.notification.notification.Notifications;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class TraitementAnnoncePublieeTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-16T09:00:00Z");

    private final Notifications notifications = mock(Notifications.class);
    private final SimpleMeterRegistry metriques = new SimpleMeterRegistry();
    private final TraitementAnnoncePubliee traitement = new TraitementAnnoncePubliee(notifications, metriques,
        Clock.fixed(MAINTENANT, ZoneOffset.UTC));

    private final EvenementAnnoncePubliee evenement = new EvenementAnnoncePubliee(UUID.randomUUID(), 1,
        Instant.parse("2026-12-16T08:59:59Z"), UUID.randomUUID(), "Figurine Orc édition festival", "FIGURINES",
        "DON", "chloe");

    @Test
    void unNouvelEvenementCreeUneNotificationParMembreInteresse() {
        when(notifications.reserverEvenement(evenement.idEvenement(), MAINTENANT)).thenReturn(true);
        when(notifications.creerPourLesInteresses(evenement)).thenReturn(2);

        assertThat(traitement.traiter(evenement)).isEqualTo(2);

        assertThat(metriques.counter("notification.evenements.recus", "resultat", "traite").count()).isEqualTo(1);
        assertThat(metriques.counter("notification.notifications.creees").count()).isEqualTo(2);
    }

    @Test
    void unEvenementDejaTraiteNeCreeRien() {
        when(notifications.reserverEvenement(evenement.idEvenement(), MAINTENANT)).thenReturn(false);

        assertThat(traitement.traiter(evenement)).isZero();

        verify(notifications, never()).creerPourLesInteresses(any());
        assertThat(metriques.counter("notification.evenements.recus", "resultat", "doublon").count()).isEqualTo(1);
    }
}
