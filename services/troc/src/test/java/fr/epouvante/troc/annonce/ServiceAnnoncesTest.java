package fr.epouvante.troc.annonce;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import fr.epouvante.troc.annonce.moderation.DetecteurCoordonnees;
import fr.epouvante.troc.annonce.moderation.ModerationAutomatique;
import fr.epouvante.troc.evenement.EvenementAnnoncePubliee;
import fr.epouvante.troc.outbox.Outbox;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/** Cas d'utilisation du service troc : proposer (US-02, US-03) et consulter (US-01). */
class ServiceAnnoncesTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-15T10:00:00Z");

    private final AnnonceRepository depot = mock(AnnonceRepository.class);
    private final Outbox outbox = mock(Outbox.class);
    private final SimpleMeterRegistry metriques = new SimpleMeterRegistry();
    private final ServiceAnnonces service = new ServiceAnnonces(depot, new DetecteurCoordonnees(),
        new ModerationAutomatique(List.of("contrefaçon")), outbox, metriques, Clock.fixed(MAINTENANT, ZoneOffset.UTC));

    private static ContenuAnnonce contenu(String titre, String description, String contrepartie) {
        return new ContenuAnnonce(titre, description, contrepartie == null ? TypeAnnonce.DON : TypeAnnonce.ECHANGE,
            Categorie.FIGURINES, EtatObjet.BON, contrepartie);
    }

    @Test
    void publieUneAnnonceConformeEtEmetLEvenementDansLaMemeTransaction() {
        when(depot.save(any(Annonce.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Annonce annonce = service.proposer("membre-1",
            contenu("Figurine Orc édition festival", "Figurine de 30 cm, boîte d'origine, jamais déballée.", null));

        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.PUBLIEE);
        ArgumentCaptor<UUID> idEvenement = ArgumentCaptor.forClass(UUID.class);
        ArgumentCaptor<EvenementAnnoncePubliee> evenement = ArgumentCaptor.forClass(EvenementAnnoncePubliee.class);
        verify(outbox).enregistrer(idEvenement.capture(), eq("annonce.publiee"), eq(annonce.getId().toString()),
            evenement.capture());
        assertThat(evenement.getValue()).isEqualTo(new EvenementAnnoncePubliee(idEvenement.getValue(), 1, MAINTENANT,
            annonce.getId(), "Figurine Orc édition festival", Categorie.FIGURINES, TypeAnnonce.DON, "membre-1"));
        assertThat(metriques.counter("troc.annonces.proposees", "statut", "PUBLIEE").count()).isEqualTo(1);
    }

    @Test
    void soumetAuModerateurUneAnnonceContenantUnTermeSensibleSansEmettreDEvenement() {
        when(depot.save(any(Annonce.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Annonce annonce = service.proposer("membre-1",
            contenu("Figurine contrefaçon Orc", "Figurine de 30 cm, boîte d'origine, jamais déballée.", null));

        assertThat(annonce.getStatut()).isEqualTo(StatutAnnonce.A_VERIFIER);
        verify(outbox, never()).enregistrer(any(), anyString(), anyString(), any());
        assertThat(metriques.counter("troc.annonces.proposees", "statut", "A_VERIFIER").count()).isEqualTo(1);
    }

    @Test
    void refuseUneAnnonceContenantDesCoordonneesEnIndiquantLesChampsConcernes() {
        CoordonneesInterditesException refus = catchThrowableOfType(CoordonneesInterditesException.class,
            () -> service.proposer("membre-1", contenu("Orc, appelez le 0612345678",
                "Figurine de 30 cm, boîte d'origine, jamais déballée.", "voir www.exemple.fr")));

        assertThat(refus.champs()).containsExactly("titre", "contrepartie");
        verify(depot, never()).save(any());
        verify(outbox, never()).enregistrer(any(), anyString(), anyString(), any());
        assertThat(metriques.counter("troc.annonces.refusees", "motif", "coordonnees").count()).isEqualTo(1);
    }

    @Test
    void consulteLesAnnoncesPublieesDuPlusRecentAuPlusAncien() {
        Page<Annonce> page = new PageImpl<>(List.of());
        Pageable attendu = PageRequest.of(2, 10, Sort.by(Sort.Order.desc("publieeLe"), Sort.Order.asc("id")));
        when(depot.findByStatut(StatutAnnonce.PUBLIEE, attendu)).thenReturn(page);

        assertThat(service.consulter(Optional.empty(), 2, 10)).isSameAs(page);
    }

    @Test
    void filtreLesAnnoncesPublieesParCategorie() {
        Page<Annonce> page = new PageImpl<>(List.of());
        when(depot.findByStatutAndCategorie(eq(StatutAnnonce.PUBLIEE), eq(Categorie.FILMS), any())).thenReturn(page);

        assertThat(service.consulter(Optional.of(Categorie.FILMS), 0, 20)).isSameAs(page);
    }

    @Test
    void neMontreUneAnnonceQueSiElleEstPubliee() {
        UUID id = UUID.randomUUID();
        when(depot.findByIdAndStatut(id, StatutAnnonce.PUBLIEE)).thenReturn(Optional.empty());

        assertThat(service.publiee(id)).isEmpty();
    }

    // ----- US-04 : file de modération ---------------------------------------------------------------------

    private static final Instant PROPOSEE_LE = Instant.parse("2026-12-14T18:00:00Z");

    private Annonce enBase(boolean aVerifier) {
        Annonce annonce = Annonce.proposer("membre-1", contenu("Figurine contrefaçon Orc",
            "Figurine de 30 cm, boîte d'origine, jamais déballée.", null), aVerifier, PROPOSEE_LE);
        when(depot.findById(annonce.getId())).thenReturn(Optional.of(annonce));
        when(depot.save(annonce)).thenReturn(annonce);
        return annonce;
    }

    @Test
    void presenteLaFileDeModerationDesPlusAnciennesAuxPlusRecentes() {
        Page<Annonce> page = new PageImpl<>(List.of());
        Pageable attendu = PageRequest.of(1, 10, Sort.by(Sort.Order.asc("creeLe"), Sort.Order.asc("id")));
        when(depot.findByStatut(StatutAnnonce.A_VERIFIER, attendu)).thenReturn(page);

        assertThat(service.fileDeModeration(1, 10)).isSameAs(page);
    }

    @Test
    void valideUneAnnonceEtEmetLEvenementAuNomDeSonAuteur() {
        Annonce annonce = enBase(true);

        Annonce validee = service.valider(annonce.getId(), "moderateur-1");

        assertThat(validee.getStatut()).isEqualTo(StatutAnnonce.PUBLIEE);
        verify(depot).save(annonce);
        ArgumentCaptor<UUID> idEvenement = ArgumentCaptor.forClass(UUID.class);
        ArgumentCaptor<EvenementAnnoncePubliee> evenement = ArgumentCaptor.forClass(EvenementAnnoncePubliee.class);
        verify(outbox).enregistrer(idEvenement.capture(), eq("annonce.publiee"), eq(annonce.getId().toString()),
            evenement.capture());
        // L'auteur de l'événement est celui de l'annonce, pas le modérateur : notification exclut l'auteur
        assertThat(evenement.getValue()).isEqualTo(new EvenementAnnoncePubliee(idEvenement.getValue(), 1, MAINTENANT,
            annonce.getId(), "Figurine contrefaçon Orc", Categorie.FIGURINES, TypeAnnonce.DON, "membre-1"));
        assertThat(metriques.counter("troc.annonces.moderees", "decision", "PUBLIEE").count()).isEqualTo(1);
    }

    @Test
    void refuseUneAnnonceSansEmettreDEvenement() {
        Annonce annonce = enBase(true);

        Annonce refusee = service.refuser(annonce.getId(), "moderateur-1", "objet interdit");

        assertThat(refusee.getStatut()).isEqualTo(StatutAnnonce.REFUSEE);
        assertThat(refusee.getMotifRefus()).isEqualTo("objet interdit");
        assertThat(refusee.getModereeLe()).isEqualTo(MAINTENANT);
        verify(depot).save(annonce);
        verify(outbox, never()).enregistrer(any(), anyString(), anyString(), any());
        assertThat(metriques.counter("troc.annonces.moderees", "decision", "REFUSEE").count()).isEqualTo(1);
    }

    @Test
    void uneAnnonceInconnueEstIntrouvable() {
        UUID id = UUID.randomUUID();
        when(depot.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.valider(id, "moderateur-1")).isInstanceOf(AnnonceIntrouvableException.class);
        assertThatThrownBy(() -> service.refuser(id, "moderateur-1", "objet interdit"))
            .isInstanceOf(AnnonceIntrouvableException.class);
        verify(outbox, never()).enregistrer(any(), anyString(), anyString(), any());
    }

    @Test
    void uneAnnonceDejaPublieeNEstNiModereeNiRepubliee() {
        Annonce publiee = enBase(false);

        assertThatThrownBy(() -> service.valider(publiee.getId(), "moderateur-1"))
            .isInstanceOf(AnnonceDejaModereeException.class);
        verify(depot, never()).save(any());
        verify(outbox, never()).enregistrer(any(), anyString(), anyString(), any());
        assertThat(metriques.find("troc.annonces.moderees").counters()).isEmpty();
    }

    @Test
    void compteLesAnnoncesEnAttenteDeModeration() {
        when(depot.countByStatut(StatutAnnonce.A_VERIFIER)).thenReturn(3L);

        assertThat(metriques.get("troc.moderation.en_attente").gauge().value()).isEqualTo(3);
    }
}
