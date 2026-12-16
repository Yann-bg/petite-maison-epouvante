package fr.epouvante.troc.evenement;

import java.time.Instant;
import java.util.UUID;

import fr.epouvante.troc.annonce.Categorie;
import fr.epouvante.troc.annonce.TypeAnnonce;

/**
 * Contrat de l'événement {@code annonce.publiee}, version 1 (voir {@code services/troc/README.md}).
 *
 * <p>Toute évolution reste rétrocompatible (ajout de champ facultatif) ; un changement incompatible
 * crée une version 2 publiée en parallèle tant que des consommateurs lisent la version 1.
 *
 * @param idEvenement identifiant unique : le consommateur s'en sert pour ignorer un doublon
 * @param version     version du contrat
 * @param survenuLe   instant de la publication de l'annonce
 * @param auteur      identifiant Keycloak de l'auteur, pour ne pas le notifier de sa propre annonce
 */
public record EvenementAnnoncePubliee(
    UUID idEvenement,
    int version,
    Instant survenuLe,
    UUID idAnnonce,
    String titre,
    Categorie categorie,
    TypeAnnonce typeAnnonce,
    String auteur) {

    /** Type de l'événement et nom du topic Kafka. */
    public static final String TYPE = "annonce.publiee";

    /** Version du schéma produite par ce service ; incrémentée à toute évolution incompatible. */
    public static final int VERSION_SCHEMA = 1;
}
