package fr.epouvante.troc.annonce.api.dto;

import java.time.Instant;
import java.util.UUID;

import fr.epouvante.troc.annonce.Annonce;
import fr.epouvante.troc.annonce.Categorie;
import fr.epouvante.troc.annonce.EtatObjet;
import fr.epouvante.troc.annonce.TypeAnnonce;

/**
 * Annonce de la file de modération : tout le contenu à juger, sans l'auteur. Le modérateur décide sur le
 * contenu seul, sans savoir qui l'a proposé (minimisation des données, impartialité).
 */
public record AnnonceAModerer(
    UUID id,
    String titre,
    String description,
    TypeAnnonce type,
    Categorie categorie,
    EtatObjet etat,
    String contrepartie,
    Instant creeLe) {

    public static AnnonceAModerer de(Annonce annonce) {
        return new AnnonceAModerer(annonce.getId(), annonce.getTitre(), annonce.getDescription(), annonce.getType(),
            annonce.getCategorie(), annonce.getEtat(), annonce.getContrepartie(), annonce.getCreeLe());
    }
}
