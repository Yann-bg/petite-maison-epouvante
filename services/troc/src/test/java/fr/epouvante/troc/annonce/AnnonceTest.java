package fr.epouvante.troc.annonce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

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
}
