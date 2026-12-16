package fr.epouvante.troc.annonce;

/**
 * Contenu saisi par le membre. Les longueurs et la présence des champs sont validées à l'entrée de l'API
 * (Bean Validation) et garanties une seconde fois par les contraintes de la base.
 *
 * @param contrepartie contrepartie recherchée, uniquement pour un échange ; {@code null} sinon
 */
public record ContenuAnnonce(
    String titre,
    String description,
    TypeAnnonce type,
    Categorie categorie,
    EtatObjet etat,
    String contrepartie) {
}
