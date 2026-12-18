package fr.epouvante.troc.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contrat de l'événement {@code annonce.publiee} version 1, source unique partagée avec le consommateur
 * ({@code contrats/annonce.publiee/v1.json} à la racine du dépôt). Le producteur vérifie que ce qu'il écrit
 * a exactement la forme de l'exemple : mêmes champs, mêmes types, mêmes formats.
 */
public final class ContratAnnoncePubliee {

    private static final Path EXEMPLE = Path.of("../../contrats/annonce.publiee/v1.json");

    private ContratAnnoncePubliee() {
    }

    public static void verifier(JsonMapper json, JsonNode evenement) {
        JsonNode exemple = lireExemple(json);
        assertThat(noms(evenement)).as("champs de l'événement (contrat %s)", EXEMPLE).isEqualTo(noms(exemple));
        for (String champ : noms(exemple)) {
            assertThat(evenement.get(champ).getNodeType()).as("type du champ %s", champ)
                .isEqualTo(exemple.get(champ).getNodeType());
        }
        assertThatCode(() -> UUID.fromString(evenement.get("idEvenement").asString())).doesNotThrowAnyException();
        assertThatCode(() -> UUID.fromString(evenement.get("idAnnonce").asString())).doesNotThrowAnyException();
        assertThatCode(() -> Instant.parse(evenement.get("survenuLe").asString())).doesNotThrowAnyException();
        assertThat(evenement.get("version").asInt()).isEqualTo(exemple.get("version").asInt());
    }

    private static JsonNode lireExemple(JsonMapper json) {
        try {
            return json.readTree(Files.readString(EXEMPLE));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Set<String> noms(JsonNode noeud) {
        return new TreeSet<>(noeud.propertyNames());
    }
}
