package fr.epouvante.notification.evenement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import fr.epouvante.notification.notification.Notifications;

class PurgeEvenementsTraitesTest {

    @Test
    void oublieLesEvenementsPlusAnciensQueLaRetention() {
        Notifications notifications = mock(Notifications.class);
        when(notifications.purgerEvenementsTraitesAvant(Instant.parse("2026-11-16T03:30:00Z"))).thenReturn(4);
        PurgeEvenementsTraites purge = new PurgeEvenementsTraites(notifications,
            Clock.fixed(Instant.parse("2026-12-16T03:30:00Z"), ZoneOffset.UTC), Duration.ofDays(30));

        assertThat(purge.purger()).isEqualTo(4);
    }
}
