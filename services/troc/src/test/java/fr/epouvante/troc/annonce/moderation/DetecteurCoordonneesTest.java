package fr.epouvante.troc.annonce.moderation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Règle « coordonnées interdites » (ENF-02) : e-mail, téléphone ou lien dans un texte public. */
class DetecteurCoordonneesTest {

    private final DetecteurCoordonnees detecteur = new DetecteurCoordonnees();

    @ParameterizedTest(name = "téléphone refusé : {0}")
    @ValueSource(strings = {
        "Appelez le 06 12 34 56 78 après 18 h",
        "tel 0612345678",
        "joignable au 06.12.34.56.78",
        "joignable au 06-12-34-56-78",
        "+33 6 12 34 56 78",
        "+33612345678",
        "0033 6 12 34 56 78",
        "+44 20 7946 0958 (boutique de Londres)"
    })
    void detecteUnNumeroDeTelephone(String texte) {
        assertThat(detecteur.contientDesCoordonnees(texte)).isTrue();
    }

    @ParameterizedTest(name = "e-mail refusé : {0}")
    @ValueSource(strings = {
        "écrivez à fan.horreur@example.com",
        "FAN_HORREUR+troc@Example.FR",
        "fan.horreur arobase example.com",
        "fan.horreur (at) example.com",
        "fan.horreur [at] example.com"
    })
    void detecteUneAdresseElectronique(String texte) {
        assertThat(detecteur.contientDesCoordonnees(texte)).isTrue();
    }

    @ParameterizedTest(name = "lien refusé : {0}")
    @ValueSource(strings = {
        "photos sur https://exemple.fr/orc",
        "voir http://exemple.fr",
        "voir www.exemple.fr",
        "voir exemple.fr/orc",
        "rendez-vous sur discord.gg/abc"
    })
    void detecteUnLien(String texte) {
        assertThat(detecteur.contientDesCoordonnees(texte)).isTrue();
    }

    @ParameterizedTest(name = "texte accepté : {0}")
    @ValueSource(strings = {
        "Figurine Orc édition festival 2024, boîte d'origine, 30 cm.",
        "Lot de 12 Blu-ray, tous en très bon état.",
        "Affiche 120 x 160 du festival, pliée en 4.",
        "Échange contre le tome 3. Prix d'origine 45,90 euros.",
        "Fanzine n° 42, édition 1998, rare.",
        "Il manque une pièce. Voir photos. Merci !"
    })
    void accepteUnTexteSansCoordonnees(String texte) {
        assertThat(detecteur.contientDesCoordonnees(texte)).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void accepteUnTexteAbsent(String texte) {
        assertThat(detecteur.contientDesCoordonnees(texte)).isFalse();
    }

    @Test
    void resisteAUneEntreeMalveillanteSansRetourArriereExplosif() {
        // Protection contre le déni de service par expression régulière (ReDoS) :
        // une entrée longue et presque conforme doit être traitée instantanément.
        String texte = "0".repeat(2_000) + "@".repeat(2_000) + "a.".repeat(2_000);
        long debut = System.nanoTime();
        detecteur.contientDesCoordonnees(texte);
        assertThat((System.nanoTime() - debut) / 1_000_000).isLessThan(200);
    }
}
