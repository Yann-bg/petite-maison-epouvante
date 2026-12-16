package fr.epouvante.notification.evenement;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

/**
 * Le consommateur sait lire l'exemple de référence du contrat ({@code contrats/annonce.publiee/v1.json}),
 * le même que celui auquel le service troc compare les messages qu'il écrit réellement dans Kafka.
 * Une modification du contrat relance la CI des deux services.
 */
class ContratAnnoncePublieeTest {

    private static final Path EXEMPLE = Path.of("../../contrats/annonce.publiee/v1.json");

    @Test
    void lExempleDuContratEstLuIntegralement() throws IOException {
        EvenementAnnoncePubliee lu = new LecteurEvenement(JsonMapper.builder().build())
            .lire("6f0e0c53-0b9c-4c6e-9a51-2f7d3c1e8a10", Files.readString(EXEMPLE));

        assertThat(lu).isEqualTo(new EvenementAnnoncePubliee(UUID.fromString("6f0e0c53-0b9c-4c6e-9a51-2f7d3c1e8a10"),
            1, Instant.parse("2026-12-15T10:00:00Z"), UUID.fromString("0b9c2d41-7e5f-4a8b-b1c3-9d2e6f4a5b70"),
            "Figurine Orc édition festival", "FIGURINES", "DON", "3c5d1f6e-8a2b-4c9d-a7e1-5b0f2d4c6a81"));
    }
}
