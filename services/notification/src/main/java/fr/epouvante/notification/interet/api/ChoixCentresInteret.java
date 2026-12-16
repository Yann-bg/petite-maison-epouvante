package fr.epouvante.notification.interet.api;

import java.util.Set;

import fr.epouvante.notification.interet.Categorie;
import jakarta.validation.constraints.NotNull;

/**
 * Corps de {@code PUT /api/notifications/centres-interet}. Un ensemble : une catégorie répétée ne compte
 * qu'une fois ; une liste vide retire tous les centres d'intérêt. La taille est bornée par l'énumération.
 */
public record ChoixCentresInteret(@NotNull(message = "obligatoire") Set<@NotNull(message = "obligatoire") Categorie> categories) {
}
