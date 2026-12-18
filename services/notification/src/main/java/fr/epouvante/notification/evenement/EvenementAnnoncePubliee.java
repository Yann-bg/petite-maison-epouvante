package fr.epouvante.notification.evenement;

import java.time.Instant;
import java.util.UUID;

/**
 * Événement {@code annonce.publiee}, version 1, tel que ce service le lit (contrat décrit dans le README du
 * service troc). Copie volontaire plutôt que bibliothèque partagée : chaque service possède sa propre lecture
 * du contrat, et le troc peut ajouter des champs facultatifs sans livrer en même temps le service notification.
 *
 * <p>La catégorie reste une chaîne (lecteur tolérant) : une catégorie inconnue d'ici ne correspond à aucun
 * centre d'intérêt, sans bloquer la consommation.
 */
public record EvenementAnnoncePubliee(
    UUID idEvenement,
    Integer version,
    Instant survenuLe,
    UUID idAnnonce,
    String titre,
    String categorie,
    String typeAnnonce,
    String auteur) {

    /** Nom du topic Kafka et type de l'événement. */
    public static final String TYPE = "annonce.publiee";

    /** Seule version de schéma lue par ce service. */
    public static final int VERSION_SCHEMA = 1;
}
