package fr.epouvante.notification.evenement;

import java.util.UUID;

import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lit et valide un message {@code annonce.publiee}. Frontière de confiance du consommateur : un événement
 * accepté ici peut toujours être enregistré. Les limites reprennent celles du schéma de la base (titre de
 * 80 caractères, catégorie de 32, auteur de 255) : un message qui les dépasse échouerait à chaque essai et
 * bloquerait sa partition ; il est rejeté d'emblée.
 *
 * <p>Les champs inconnus sont ignorés (évolution compatible du contrat, Jackson 3 par défaut).
 */
@Component
public class LecteurEvenement {

    static final int TITRE_MAX = 80;
    static final int CATEGORIE_MAX = 32;
    static final int AUTEUR_MAX = 255;

    private final JsonMapper json;

    public LecteurEvenement(JsonMapper json) {
        this.json = json;
    }

    /**
     * @param idEnTete valeur de l'en-tête Kafka {@code id-evenement}, ou {@code null} s'il est absent
     * @param valeur   corps JSON du message
     * @throws EvenementInvalideException si le message ne respecte pas le contrat version 1
     */
    public EvenementAnnoncePubliee lire(String idEnTete, String valeur) {
        EvenementAnnoncePubliee evenement = decoder(valeur);
        if (evenement.version() == null || evenement.version() != EvenementAnnoncePubliee.VERSION_SCHEMA) {
            throw new EvenementInvalideException("version " + evenement.version() + " non prise en charge");
        }
        obligatoire(evenement.idEvenement(), "idEvenement");
        obligatoire(evenement.survenuLe(), "survenuLe");
        obligatoire(evenement.idAnnonce(), "idAnnonce");
        texte(evenement.titre(), "titre", TITRE_MAX);
        texte(evenement.categorie(), "categorie", CATEGORIE_MAX);
        texte(evenement.auteur(), "auteur", AUTEUR_MAX);
        if (idEnTete != null && !idEnTete.equals(evenement.idEvenement().toString())) {
            throw new EvenementInvalideException("en-tête id-evenement différent de l'identifiant du corps");
        }
        return evenement;
    }

    private EvenementAnnoncePubliee decoder(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            throw new EvenementInvalideException("message vide");
        }
        try {
            EvenementAnnoncePubliee evenement = json.readValue(valeur, EvenementAnnoncePubliee.class);
            if (evenement == null) {
                throw new EvenementInvalideException("message vide");
            }
            return evenement;
        } catch (JacksonException e) {
            // Le motif ne recopie pas le contenu du message (données personnelles possibles)
            throw new EvenementInvalideException("JSON illisible", e);
        }
    }

    private static void obligatoire(Object valeur, String champ) {
        if (valeur == null) {
            throw new EvenementInvalideException("champ " + champ + " absent");
        }
    }

    private static void texte(String valeur, String champ, int longueurMax) {
        if (valeur == null || valeur.isBlank()) {
            throw new EvenementInvalideException("champ " + champ + " absent ou vide");
        }
        if (valeur.length() > longueurMax) {
            throw new EvenementInvalideException("champ " + champ + " trop long (" + longueurMax + " au plus)");
        }
    }
}
