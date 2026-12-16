package fr.epouvante.troc.annonce.moderation;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Détecte des coordonnées personnelles dans un texte public (règle ENF-02) : numéro de téléphone,
 * adresse électronique (y compris les formes déguisées « arobase », « (at) ») ou lien.
 *
 * <p>Les échanges entre membres passent par la plateforme : une annonce qui contient des coordonnées
 * est refusée immédiatement. Toutes les répétitions des expressions sont bornées, ce qui garantit
 * un temps de traitement linéaire même sur une entrée malveillante (pas de ReDoS).
 */
@Component
public class DetecteurCoordonnees {

    private static final List<Pattern> MOTIFS = List.of(
        // Téléphone français : 06 12 34 56 78, 06.12.34.56.78, +33 6 12 34 56 78, 0033 6…
        Pattern.compile("(?:\\+33|0033|\\b0)[ .-]?[1-9](?:[ .-]?\\d{2}){4}\\b"),
        // Téléphone international : + indicatif suivi de 6 à 14 chiffres, séparateurs simples
        Pattern.compile("\\+\\d{1,3}(?:[ .-]?\\d){6,14}\\b"),
        // Adresse électronique
        Pattern.compile("[a-z0-9._%+-]{1,64}@[a-z0-9-]{1,63}(?:\\.[a-z0-9-]{1,63}){1,4}"),
        // Adresse électronique déguisée : « nom arobase domaine.fr », « nom (at) domaine.fr »
        Pattern.compile("[a-z0-9._%+-]{1,64} {0,3}(?:arobase|\\(at\\)|\\[at\\]|\\(arobase\\)) {0,3}[a-z0-9-]{1,63}\\.[a-z]{2,10}"),
        // Lien explicite
        Pattern.compile("\\bhttps?://|\\bwww\\."),
        // Nom de domaine nu : exemple.fr/orc, discord.gg/abc
        Pattern.compile("\\b[a-z0-9-]{1,63}\\.(?:fr|com|net|org|eu|be|ch|uk|io|gg|co|me|ly|info|shop|store|link)\\b")
    );

    /**
     * @param texte texte saisi par un membre (titre, description, contrepartie) ; {@code null} accepté
     * @return {@code true} si le texte contient au moins une coordonnée personnelle
     */
    public boolean contientDesCoordonnees(String texte) {
        if (texte == null || texte.isBlank()) {
            return false;
        }
        String normalise = normaliser(texte);
        return MOTIFS.stream().anyMatch(motif -> motif.matcher(normalise).find());
    }

    /**
     * NFKC ramène les variantes typographiques (chiffres pleine chasse, ligatures) à leur forme simple,
     * les espaces insécables deviennent des espaces : une coordonnée ne peut pas être masquée ainsi.
     */
    private static String normaliser(String texte) {
        return Normalizer.normalize(texte, Normalizer.Form.NFKC)
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
            .toLowerCase(Locale.ROOT);
    }
}
