package fr.epouvante.troc.annonce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/** Création d'une annonce et effet de la modération automatique sur son statut. */
class AnnonceTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-15T10:00:00Z");

    private static ContenuAnnonce don() {
        return new ContenuAnnonce("Figurine Orc édition festival", "Figurine de 30 cm, boîte d'origine, jamais déballée.",
            TypeAnnonce.DON, Categorie.FIGURINES, EtatObjet.NEUF, null);
    }

    @Test
    void uneAnnonceConformeEstPublieeImmediatement() {
        Annonce annonce = Annonce.proposer("membre-1", don(), false, MAINTENANT);

        assertThat(annonce.getId()).isNotNull();
        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.PUBLIEE);
        assertThat(annonce.estPubliee()).isTrue();
        assertThat(annonce.getCreeLe()).isEqualTo(MAINTENANT);
        assertThat(annonce.getPublieeLe()).isEqualTo(MAINTENANT);
        assertThat(annonce.getAuteur()).isEqualTo("membre-1");
        assertThat(annonce.getTitre()).isEqualTo("Figurine Orc édition festival");
        assertThat(annonce.getCategorie()).isEqualTo(Categorie.FIGURINES);
        assertThat(annonce.getType()).isEqualTo(TypeAnnonce.DON);
        assertThat(annonce.getEtat()).isEqualTo(EtatObjet.NEUF);
        assertThat(annonce.getContrepartie()).isNull();
    }

    @Test
    void uneAnnonceSignaleeParLaModerationAttendUnModerateur() {
        Annonce annonce = Annonce.proposer("membre-1", don(), true, MAINTENANT);

        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.A_VERIFIER);
        assertThat(annonce.estPubliee()).isFalse();
        assertThat(annonce.getPublieeLe()).isNull();
    }

    @Test
    void chaqueAnnonceRecoitUnIdentifiantDistinct() {
        assertThat(Annonce.proposer("m", don(), false, MAINTENANT).getId())
            .isNotEqualTo(Annonce.proposer("m", don(), false, MAINTENANT).getId());
    }

    @Test
    void unEchangePeutPreciserLaContrepartieRecherchee() {
        var echange = new ContenuAnnonce("Affiche Evil Ed 1998", "Affiche originale pliée, très bon état général.",
            TypeAnnonce.ECHANGE, Categorie.AFFICHES, EtatObjet.TRES_BON, "Fanzine n° 1");

        assertThat(Annonce.proposer("m", echange, false, MAINTENANT).getContrepartie()).isEqualTo("Fanzine n° 1");
    }

    @Test
    void unDonNeDemandePasDeContrepartie() {
        var donAvecContrepartie = new ContenuAnnonce("Figurine Orc édition festival", "Figurine de 30 cm, boîte d'origine.",
            TypeAnnonce.DON, Categorie.FIGURINES, EtatObjet.NEUF, "un fanzine");

        assertThatIllegalArgumentException()
            .isThrownBy(() -> Annonce.proposer("m", donAvecContrepartie, false, MAINTENANT))
            .withMessageContaining("contrepartie");
    }

    @Test
    void lAuteurEstObligatoire() {
        assertThatIllegalArgumentException().isThrownBy(() -> Annonce.proposer(" ", don(), false, MAINTENANT));
    }

    // ----- US-04 : décision du modérateur ---------------------------------------------------------------

    private static final Instant DECISION = Instant.parse("2026-12-16T08:30:00Z");

    private static Annonce aVerifier() {
        return Annonce.proposer("membre-1", don(), true, MAINTENANT);
    }

    @Test
    void unModerateurValideUneAnnonceAVerifier() {
        Annonce annonce = aVerifier();

        annonce.valider("moderateur-1", DECISION);

        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.PUBLIEE);
        assertThat(annonce.estPubliee()).isTrue();
        assertThat(annonce.getPublieeLe()).as("date de publication = date de la décision").isEqualTo(DECISION);
        assertThat(annonce.getModereePar()).isEqualTo("moderateur-1");
        assertThat(annonce.getModereeLe()).isEqualTo(DECISION);
        assertThat(annonce.getMotifRefus()).isNull();
        assertThat(annonce.getAuteur()).as("l'auteur ne change pas").isEqualTo("membre-1");
    }

    @Test
    void unModerateurRefuseUneAnnonceAVerifierAvecUnMotif() {
        Annonce annonce = aVerifier();

        annonce.refuser("moderateur-1", "objet interdit", DECISION);

        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.REFUSEE);
        assertThat(annonce.estPubliee()).isFalse();
        assertThat(annonce.getPublieeLe()).isNull();
        assertThat(annonce.getMotifRefus()).isEqualTo("objet interdit");
        assertThat(annonce.getModereePar()).isEqualTo("moderateur-1");
        assertThat(annonce.getModereeLe()).isEqualTo(DECISION);
    }

    @Test
    void unRefusSansMotifEstImpossible() {
        Annonce annonce = aVerifier();

        assertThatIllegalArgumentException().isThrownBy(() -> annonce.refuser("moderateur-1", "  ", DECISION));
        assertThatIllegalArgumentException().isThrownBy(() -> annonce.refuser("moderateur-1", null, DECISION));
        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.A_VERIFIER);
    }

    @Test
    void uneAnnonceDejaPublieeNePeutPlusEtreModeree() {
        Annonce publiee = Annonce.proposer("membre-1", don(), false, MAINTENANT);

        assertThatThrownBy(() -> publiee.valider("moderateur-1", DECISION))
            .isInstanceOf(AnnonceDejaModereeException.class);
        assertThatThrownBy(() -> publiee.refuser("moderateur-1", "objet interdit", DECISION))
            .isInstanceOf(AnnonceDejaModereeException.class);
        assertThat(publiee.getStatut()).isEqualTo(StatutAnnonce.PUBLIEE);
        assertThat(publiee.getPublieeLe()).as("la date de publication d'origine est conservée").isEqualTo(MAINTENANT);
    }

    @Test
    void uneAnnonceRefuseeNePeutPasEtreValideeEnsuite() {
        Annonce annonce = aVerifier();
        annonce.refuser("moderateur-1", "objet interdit", DECISION);

        assertThatThrownBy(() -> annonce.valider("moderateur-2", DECISION.plusSeconds(60)))
            .isInstanceOf(AnnonceDejaModereeException.class);
        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.REFUSEE);
        assertThat(annonce.getModereePar()).isEqualTo("moderateur-1");
    }

    @Test
    void unModerateurNeTraitePasSaPropreAnnonce() {
        Annonce annonce = aVerifier();

        assertThatThrownBy(() -> annonce.valider("membre-1", DECISION)).isInstanceOf(AutoModerationException.class);
        assertThatThrownBy(() -> annonce.refuser("membre-1", "objet interdit", DECISION))
            .isInstanceOf(AutoModerationException.class);
        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.A_VERIFIER);
    }

    @Test
    void leModerateurEstObligatoire() {
        Annonce annonce = aVerifier();

        assertThatIllegalArgumentException().isThrownBy(() -> annonce.valider(" ", DECISION));
        assertThatIllegalArgumentException().isThrownBy(() -> annonce.refuser(null, "objet interdit", DECISION));
    }
}
