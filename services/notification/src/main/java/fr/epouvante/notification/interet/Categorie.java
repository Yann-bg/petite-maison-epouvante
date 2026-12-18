package fr.epouvante.notification.interet;

/**
 * Liste fermée des catégories (backlog, règles métier), commune aux annonces et aux centres d'intérêt.
 * Elle valide ce que le membre choisit ; l'événement reçu, lui, est lu de façon tolérante (voir
 * {@code EvenementAnnoncePubliee}).
 */
public enum Categorie {
    FIGURINES,
    FILMS,
    BD_COMICS,
    JEUX_DE_SOCIETE,
    FANZINE,
    AFFICHES,
    GOODIES,
    LIVRES
}
