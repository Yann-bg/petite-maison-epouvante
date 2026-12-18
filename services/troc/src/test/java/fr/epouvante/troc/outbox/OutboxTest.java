package fr.epouvante.troc.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import tools.jackson.databind.json.JsonMapper;

/** Écriture d'un événement dans la table outbox, dans la transaction métier de l'appelant. */
class OutboxTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-15T10:00:00Z");

    private final OutboxRepository depot = mock(OutboxRepository.class);
    private final PropagationTrace propagation = mock(PropagationTrace.class);
    private final Outbox outbox = new Outbox(depot, JsonMapper.builder().build(), propagation,
        Clock.fixed(MAINTENANT, ZoneOffset.UTC));

    record EvenementDeTest(UUID id, String titre) {
    }

    @Test
    void enregistreLEvenementSerialiseEnJsonAvecSaCle() {
        UUID idEvenement = UUID.randomUUID();
        outbox.enregistrer(idEvenement, "annonce.publiee", "cle-1", new EvenementDeTest(idEvenement, "Orc"));

        EvenementOutbox enregistre = capturer();
        assertThat(enregistre.getId()).isEqualTo(idEvenement);
        assertThat(enregistre.getTypeEvenement()).isEqualTo("annonce.publiee");
        assertThat(enregistre.getCle()).isEqualTo("cle-1");
        assertThat(enregistre.getCharge()).isEqualTo("{\"id\":\"" + idEvenement + "\",\"titre\":\"Orc\"}");
        assertThat(enregistre.getCreeLe()).isEqualTo(MAINTENANT);
        assertThat(enregistre.getPublieLe()).isNull();
        assertThat(enregistre.getContexteTrace()).isNull();
    }

    @Test
    void conserveLeContexteDeTraceDeLaRequetePourRelierLaPublicationALaRequete() {
        when(propagation.capturer()).thenReturn("{\"traceparent\":\"00-abc-def-01\"}");

        outbox.enregistrer(UUID.randomUUID(), "annonce.publiee", "cle-1", new EvenementDeTest(null, "Orc"));

        assertThat(capturer().getContexteTrace()).isEqualTo("{\"traceparent\":\"00-abc-def-01\"}");
    }

    private EvenementOutbox capturer() {
        ArgumentCaptor<EvenementOutbox> captor = ArgumentCaptor.forClass(EvenementOutbox.class);
        verify(depot).save(captor.capture());
        return captor.getValue();
    }
}
