package fr.epouvante.notification.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import fr.epouvante.notification.evenement.EvenementAnnoncePubliee;
import fr.epouvante.notification.interet.Categorie;
import fr.epouvante.notification.interet.CentresInteret;
import fr.epouvante.notification.support.IntegrationBase;

/** Requêtes SQL du service, exécutées sur PostgreSQL 18 réel. */
class NotificationsIT extends IntegrationBase {

    private static final Instant T0 = Instant.parse("2026-12-16T09:00:00Z");

    @Autowired
    private Notifications notifications;

    @Autowired
    private CentresInteret centresInteret;

    private UUID inserer(String destinataire, Instant creeeLe, boolean lue) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            insert into notification (id, destinataire, id_evenement, id_annonce, titre, categorie, creee_le, lue_le)
            values (?, ?, ?, ?, 'Figurine Orc édition festival', 'FIGURINES', ?, ?)
            """, id, destinataire, UUID.randomUUID(), UUID.randomUUID(), Timestamp.from(creeeLe),
            lue ? Timestamp.from(creeeLe) : null);
        return id;
    }

    private static EvenementAnnoncePubliee evenement(String auteur, String categorie) {
        return new EvenementAnnoncePubliee(UUID.randomUUID(), 1, T0, UUID.randomUUID(), "Figurine Orc édition festival",
            categorie, "DON", auteur);
    }

    @Test
    void unIdentifiantDEvenementNeSeReserveQuUneFois() {
        UUID id = UUID.randomUUID();

        assertThat(notifications.reserverEvenement(id, T0)).isTrue();
        assertThat(notifications.reserverEvenement(id, T0)).isFalse();
    }

    @Test
    void laDiffusionCibleLesMembresInteressesSaufLAuteurEtNeSeRepetePas() {
        centresInteret.remplacer("alice", EnumSet.of(Categorie.FIGURINES));
        centresInteret.remplacer("bruno", EnumSet.of(Categorie.FILMS));
        centresInteret.remplacer("chloe", EnumSet.of(Categorie.FIGURINES));
        EvenementAnnoncePubliee evenement = evenement("chloe", "FIGURINES");

        assertThat(notifications.creerPourLesInteresses(evenement)).isEqualTo(1);
        assertThat(notifications.creerPourLesInteresses(evenement)).as("contrainte d'unicité").isZero();
        assertThat(notifications.creerPourLesInteresses(evenement("chloe", "VINYLES"))).isZero();
    }

    @Test
    void laListeEstTrieeDuPlusRecentAuPlusAncienEtCompteLesNonLues() {
        UUID ancienne = inserer("alice", T0, true);
        UUID recente = inserer("alice", T0.plusSeconds(60), false);
        UUID intermediaire = inserer("alice", T0.plusSeconds(30), false);
        inserer("bruno", T0.plusSeconds(90), false);

        PageNotifications premiere = notifications.lister("alice", 0, 2);
        PageNotifications seconde = notifications.lister("alice", 1, 2);

        assertThat(premiere.contenu()).extracting(Notification::id).containsExactly(recente, intermediaire);
        assertThat(seconde.contenu()).extracting(Notification::id).containsExactly(ancienne);
        assertThat(premiere.total()).isEqualTo(3);
        assertThat(premiere.pages()).isEqualTo(2);
        assertThat(premiere.nonLues()).as("toutes pages confondues").isEqualTo(2);
        assertThat(seconde.contenu().getFirst().lue()).isTrue();
    }

    @Test
    void unMembreSansNotificationAUneListeVide() {
        assertThat(notifications.lister("personne", 0, 20))
            .isEqualTo(new PageNotifications(List.of(), 0, 20, 0, 0, 0));
    }

    @Test
    void marquerLueEstIdempotentEtReserveAuDestinataire() {
        UUID id = inserer("alice", T0, false);

        assertThat(notifications.marquerLue(id, "bruno", T0.plusSeconds(10))).isFalse();
        assertThat(notifications.marquerLue(id, "alice", T0.plusSeconds(20))).isTrue();
        assertThat(notifications.marquerLue(id, "alice", T0.plusSeconds(30))).isTrue();
        assertThat(notifications.marquerLue(UUID.randomUUID(), "alice", T0)).isFalse();

        assertThat(jdbc.queryForObject("select lue_le from notification where id = ?", Timestamp.class, id).toInstant())
            .as("la première date de lecture est conservée").isEqualTo(T0.plusSeconds(20));
    }

    @Test
    void laPurgeNOublieQueLesEvenementsAnciens() {
        notifications.reserverEvenement(UUID.randomUUID(), T0.minusSeconds(3600));
        UUID recent = UUID.randomUUID();
        notifications.reserverEvenement(recent, T0);

        assertThat(notifications.purgerEvenementsTraitesAvant(T0.minusSeconds(60))).isEqualTo(1);
        assertThat(notifications.reserverEvenement(recent, T0)).isFalse();
    }

    @Test
    void lesCentresInteretSontRemplacesSansToucherAuxAutresMembres() {
        centresInteret.remplacer("alice", EnumSet.of(Categorie.FIGURINES, Categorie.FILMS));
        centresInteret.remplacer("bruno", EnumSet.of(Categorie.FILMS));

        centresInteret.remplacer("alice", EnumSet.of(Categorie.FILMS, Categorie.LIVRES));
        assertThat(centresInteret.lire("alice")).containsExactly(Categorie.FILMS, Categorie.LIVRES);

        centresInteret.remplacer("alice", EnumSet.noneOf(Categorie.class));
        assertThat(centresInteret.lire("alice")).isEmpty();
        assertThat(centresInteret.lire("bruno")).containsExactly(Categorie.FILMS);
    }
}
