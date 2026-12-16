package fr.epouvante.notification.interet.api;

import java.util.List;
import java.util.Set;

import fr.epouvante.notification.interet.Categorie;

/** Centres d'intérêt d'un membre, dans l'ordre de la liste des catégories. */
public record CentresInteretMembre(List<Categorie> categories) {

    static CentresInteretMembre de(Set<Categorie> categories) {
        return new CentresInteretMembre(categories.stream().sorted().toList());
    }
}
