package fr.epouvante.troc.annonce.moderation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Règle « modération automatique » (US-03, EF-10). */
class ModerationAutomatiqueTest {

    private final ModerationAutomatique moderation =
        new ModerationAutomatique(List.of("contrefaçon", "arme", "copie pirate"));

    @ParameterizedTest(name = "à vérifier : {0}")
    @ValueSource(strings = {
        "Figurine contrefaçon Orc",
        "CONTREFAÇON de figurine",
        "figurine contrefacon",             // sans cédille
        "lot de contrefaçons",              // pluriel
        "une arme de film",
        "deux armes de film",
        "Blu-ray, copie   pirate"           // espaces multiples
    })
    void soumetAuModerateurUnTexteContenantUnTermeSensible(String texte) {
        assertThat(moderation.contientUnTermeSensible(texte)).isTrue();
    }

    @ParameterizedTest(name = "conforme : {0}")
    @ValueSource(strings = {
        "Armure de chevalier zombie",       // « arme » n'est pas le début d'un autre mot
        "Figurine de l'armée des morts",
        "Copie d'écran jointe",
        "Figurine Orc édition festival"
    })
    void laissePasserUnTexteSansTermeSensible(String texte) {
        assertThat(moderation.contientUnTermeSensible(texte)).isFalse();
    }

    @Test
    void examineChaqueTexteFourni() {
        assertThat(moderation.contientUnTermeSensible("Figurine", null, "en contrefaçon")).isTrue();
        assertThat(moderation.contientUnTermeSensible("Figurine", null, "officielle")).isFalse();
    }

    @Test
    void ignoreLesTermesVidesDeLaConfiguration() {
        var sansTerme = new ModerationAutomatique(List.of(" ", ""));
        assertThat(sansTerme.contientUnTermeSensible("n'importe quel texte")).isFalse();
    }

    @Test
    void exposeLaListeDesTermes() {
        assertThat(moderation.termesSensibles()).contains("contrefaçon");
    }
}
