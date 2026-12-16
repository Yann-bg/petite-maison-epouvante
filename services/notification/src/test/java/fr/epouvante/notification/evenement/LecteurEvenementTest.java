package fr.epouvante.notification.evenement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.json.JsonMapper;

/**
 * Le lecteur est la frontière de confiance du consommateur : un message qu'il accepte doit pouvoir être
 * enregistré. Tout ce qui violerait une contrainte de la base est rejeté ici, sinon le message serait
 * réessayé indéfiniment et bloquerait sa partition.
 */
class LecteurEvenementTest {

    private static final String ID = "6f0e0c53-0b9c-4c6e-9a51-2f7d3c1e8a10";
    private static final String ANNONCE = "0b9c2d41-7e5f-4a8b-b1c3-9d2e6f4a5b70";

    private final LecteurEvenement lecteur = new LecteurEvenement(JsonMapper.builder().build());

    private static String evenement(String remplacer, String par) {
        return """
            {"idEvenement":"%s","version":1,"survenuLe":"2026-12-15T10:00:00Z","idAnnonce":"%s",
             "titre":"Figurine Orc édition festival","categorie":"FIGURINES","typeAnnonce":"DON","auteur":"chloe"}
            """.formatted(ID, ANNONCE).replace(remplacer, par);
    }

    @Test
    void unEvenementConformeEstLu() {
        EvenementAnnoncePubliee lu = lecteur.lire(ID, evenement("", ""));

        assertThat(lu).isEqualTo(new EvenementAnnoncePubliee(UUID.fromString(ID), 1,
            Instant.parse("2026-12-15T10:00:00Z"), UUID.fromString(ANNONCE), "Figurine Orc édition festival",
            "FIGURINES", "DON", "chloe"));
    }

    @Test
    void unChampAjouteParUneEvolutionCompatibleEstIgnore() {
        assertThat(lecteur.lire(ID, evenement("\"auteur\"", "\"prix\":12,\"auteur\"")).titre())
            .isEqualTo("Figurine Orc édition festival");
    }

    @Test
    void sansEnTeteLIdentifiantDuCorpsFaitFoi() {
        assertThat(lecteur.lire(null, evenement("", "")).idEvenement()).isEqualTo(UUID.fromString(ID));
    }

    @Test
    void unEnTeteContraireAuCorpsEstRejete() {
        assertThatThrownBy(() -> lecteur.lire(UUID.randomUUID().toString(), evenement("", "")))
            .isInstanceOf(EvenementInvalideException.class)
            .hasMessageContaining("id-evenement");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"{", "pas du JSON", "[]", "null"})
    void unCorpsIllisibleEstRejete(String corps) {
        assertThatThrownBy(() -> lecteur.lire(ID, corps)).isInstanceOf(EvenementInvalideException.class);
    }

    @Test
    void uneVersionInconnueEstRejetee() {
        assertThatThrownBy(() -> lecteur.lire(ID, evenement("\"version\":1", "\"version\":2")))
            .isInstanceOf(EvenementInvalideException.class)
            .hasMessageContaining("version 2");
    }

    @ParameterizedTest(name = "{0} absent")
    @CsvSource({
        "idEvenement, '\"idEvenement\":\"" + ID + "\",'",
        "survenuLe, '\"survenuLe\":\"2026-12-15T10:00:00Z\",'",
        "idAnnonce, '\"idAnnonce\":\"" + ANNONCE + "\",'",
        "titre, '\"titre\":\"Figurine Orc édition festival\",'",
        "categorie, '\"categorie\":\"FIGURINES\",'",
        "auteur, ',\"auteur\":\"chloe\"'"
    })
    void unChampObligatoireAbsentEstRejete(String champ, String fragment) {
        assertThatThrownBy(() -> lecteur.lire(null, evenement(fragment, "")))
            .isInstanceOf(EvenementInvalideException.class)
            .hasMessageContaining(champ);
    }

    @Test
    void unTitreVideEstRejete() {
        assertThatThrownBy(() -> lecteur.lire(ID, evenement("Figurine Orc édition festival", "  ")))
            .isInstanceOf(EvenementInvalideException.class)
            .hasMessageContaining("titre");
    }

    @Test
    void unTitrePlusLongQueLaBaseEstRejete() {
        assertThatThrownBy(() -> lecteur.lire(ID, evenement("Figurine Orc édition festival", "x".repeat(81))))
            .isInstanceOf(EvenementInvalideException.class)
            .hasMessageContaining("titre");
    }

    @Test
    void uneCategorieTropLongueEstRejetee() {
        assertThatThrownBy(() -> lecteur.lire(ID, evenement("FIGURINES", "X".repeat(33))))
            .isInstanceOf(EvenementInvalideException.class)
            .hasMessageContaining("categorie");
    }

    @Test
    void unAuteurTropLongEstRejete() {
        assertThatThrownBy(() -> lecteur.lire(ID, evenement("chloe", "c".repeat(256))))
            .isInstanceOf(EvenementInvalideException.class)
            .hasMessageContaining("auteur");
    }

    @Test
    void uneCategorieInconnueDuServiceEstAcceptee() {
        // Lecteur tolérant : une catégorie ajoutée côté troc ne bloque pas la consommation ; elle ne
        // correspond simplement à aucun centre d'intérêt.
        assertThat(lecteur.lire(ID, evenement("FIGURINES", "VINYLES")).categorie()).isEqualTo("VINYLES");
    }
}
