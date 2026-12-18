package fr.epouvante.notification.notification;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import fr.epouvante.notification.evenement.EvenementAnnoncePubliee;

/**
 * Accès aux notifications en SQL explicite. Toutes les lectures et mises à jour sont filtrées par
 * destinataire dans la requête elle-même : un membre ne peut ni lire ni modifier la notification d'un autre,
 * même en connaissant son identifiant (contrôle d'accès au niveau de l'objet, OWASP API1).
 */
@Repository
public class Notifications {

    private final JdbcClient sql;

    public Notifications(JdbcClient sql) {
        this.sql = sql;
    }

    /**
     * Réserve l'identifiant d'un événement : c'est le cœur de l'idempotence. Si deux consommateurs traitent le
     * même événement en même temps (rééquilibrage du groupe), le second attend la fin de la transaction du
     * premier sur la clé primaire, puis n'insère rien.
     *
     * @return {@code true} si l'événement n'avait jamais été traité
     */
    public boolean reserverEvenement(UUID idEvenement, Instant maintenant) {
        return sql.sql("""
                insert into evenement_traite (id_evenement, traite_le) values (:id, :maintenant)
                on conflict (id_evenement) do nothing
                """)
            .param("id", idEvenement)
            .param("maintenant", horodatage(maintenant))
            .update() == 1;
    }

    /**
     * Une notification par membre dont les centres d'intérêt contiennent la catégorie, sauf l'auteur, en une
     * seule requête : aucun aller-retour par membre, quel que soit leur nombre. La contrainte d'unicité
     * (destinataire, événement) est une seconde barrière contre les doublons.
     *
     * @return le nombre de notifications créées
     */
    public int creerPourLesInteresses(EvenementAnnoncePubliee evenement) {
        return sql.sql("""
                insert into notification (id, destinataire, id_evenement, id_annonce, titre, categorie, creee_le)
                select gen_random_uuid(), membre, :idEvenement, :idAnnonce, :titre, :categorie, :survenuLe
                from centre_interet
                where categorie = :categorie and membre <> :auteur
                on conflict (destinataire, id_evenement) do nothing
                """)
            .param("idEvenement", evenement.idEvenement())
            .param("idAnnonce", evenement.idAnnonce())
            .param("titre", evenement.titre())
            .param("categorie", evenement.categorie())
            .param("survenuLe", horodatage(evenement.survenuLe()))
            .param("auteur", evenement.auteur())
            .update();
    }

    public PageNotifications lister(String destinataire, int page, int taille) {
        List<Notification> contenu = sql.sql("""
                select id, id_annonce, titre, categorie, creee_le, lue_le is not null as lue
                from notification
                where destinataire = :destinataire
                order by creee_le desc, id desc
                limit :taille offset :decalage
                """)
            .param("destinataire", destinataire)
            .param("taille", taille)
            .param("decalage", (long) page * taille)
            .query((ligne, numero) -> new Notification(ligne.getObject("id", UUID.class),
                ligne.getObject("id_annonce", UUID.class), ligne.getString("titre"), ligne.getString("categorie"),
                ligne.getObject("creee_le", OffsetDateTime.class).toInstant(), ligne.getBoolean("lue")))
            .list();
        Compteurs compteurs = sql.sql("""
                select count(*) as total, count(*) filter (where lue_le is null) as non_lues
                from notification where destinataire = :destinataire
                """)
            .param("destinataire", destinataire)
            .query((ligne, numero) -> new Compteurs(ligne.getLong("total"), ligne.getLong("non_lues")))
            .single();
        int pages = (int) ((compteurs.total() + taille - 1) / taille);
        return new PageNotifications(contenu, page, taille, compteurs.total(), pages, compteurs.nonLues());
    }

    /**
     * Marque lue la notification si elle appartient au membre. Idempotent : une notification déjà lue garde
     * sa date de lecture d'origine.
     *
     * @return {@code false} si la notification n'existe pas <b>ou</b> appartient à un autre membre : les deux
     *         cas sont indiscernables pour l'appelant (404), pour ne rien révéler de l'existence des autres
     */
    public boolean marquerLue(UUID id, String destinataire, Instant maintenant) {
        return sql.sql("""
                update notification set lue_le = coalesce(lue_le, :maintenant)
                where id = :id and destinataire = :destinataire
                """)
            .param("maintenant", horodatage(maintenant))
            .param("id", id)
            .param("destinataire", destinataire)
            .update() == 1;
    }

    /** Oublie les identifiants d'événements anciens : bien au-delà de la rétention Kafka, ils ne reviendront plus. */
    public int purgerEvenementsTraitesAvant(Instant limite) {
        return sql.sql("delete from evenement_traite where traite_le < :limite").param("limite", horodatage(limite)).update();
    }

    /** Le pilote PostgreSQL lie {@code OffsetDateTime} à {@code timestamptz}, pas {@code Instant}. */
    private static OffsetDateTime horodatage(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private record Compteurs(long total, long nonLues) {
    }
}
