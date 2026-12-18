package fr.epouvante.troc.annonce.moderation;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Modération automatique (US-03, EF-10) : une annonce contenant un terme sensible n'est pas publiée
 * directement, elle entre dans la file de modération (statut {@code A_VERIFIER}).
 *
 * <p>La comparaison ignore la casse, les accents et les espaces multiples, et accepte le pluriel
 * (« contrefaçons »). Elle porte sur des mots entiers : le terme « arme » ne retient pas « armure ».
 * La liste est fournie par la configuration ({@code troc.moderation.termes-sensibles}) : l'équipe
 * la fait évoluer sans modifier le code.
 */
public class ModerationAutomatique {

    private static final Pattern DIACRITIQUES = Pattern.compile("\\p{M}+");
    private static final Pattern ESPACES = Pattern.compile("\\s+");

    private final List<String> termesSensibles;
    private final List<Pattern> motifs;

    public ModerationAutomatique(List<String> termesSensibles) {
        this.termesSensibles = termesSensibles.stream().filter(terme -> !terme.isBlank()).toList();
        this.motifs = this.termesSensibles.stream().map(ModerationAutomatique::motifDuTerme).toList();
    }

    /** @return {@code true} si l'un des textes fournis contient un terme sensible */
    public boolean contientUnTermeSensible(String... textes) {
        return Arrays.stream(textes)
            .filter(Objects::nonNull)
            .map(ModerationAutomatique::normaliser)
            .anyMatch(texte -> motifs.stream().anyMatch(motif -> motif.matcher(texte).find()));
    }

    public List<String> termesSensibles() {
        return termesSensibles;
    }

    /** « copie pirate » devient {@code \bcopie +pirate(?:s|x)?\b}. */
    private static Pattern motifDuTerme(String terme) {
        String mots = Arrays.stream(normaliser(terme).trim().split(" "))
            .map(Pattern::quote)
            .collect(Collectors.joining(" +"));
        return Pattern.compile("\\b" + mots + "(?:s|x)?\\b");
    }

    private static String normaliser(String texte) {
        String sansAccents = DIACRITIQUES.matcher(Normalizer.normalize(texte, Normalizer.Form.NFKD)).replaceAll("");
        return ESPACES.matcher(sansAccents.toLowerCase(Locale.ROOT)).replaceAll(" ");
    }
}
