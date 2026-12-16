package fr.epouvante.troc.annonce.api.dto;

import java.time.Instant;
import java.util.UUID;

import fr.epouvante.troc.annonce.Annonce;
import fr.epouvante.troc.annonce.Categorie;
import fr.epouvante.troc.annonce.EtatObjet;
import fr.epouvante.troc.annonce.TypeAnnonce;

/**
 * Vue publique d'une annonce. L'auteur n'y figure volontairement pas (minimisation des données, RGPD) :
 * les membres échangent par la plateforme, sans connaître l'identité technique de l'autre.
 */
public record AnnoncePublique(
    UUID id,
    String titre,
    String description,
    TypeAnnonce type,
    Categorie categorie,
    EtatObjet etat,
    String contrepartie,
    Instant publieeLe) {

    public static AnnoncePublique de(Annonce annonce) {
        return new AnnoncePublique(annonce.getId(), annonce.getTitre(), annonce.getDescription(), annonce.getType(),
            annonce.getCategorie(), annonce.getEtat(), annonce.getContrepartie(), annonce.getPublieeLe());
    }
}
