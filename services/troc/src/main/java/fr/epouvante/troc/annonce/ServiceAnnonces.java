package fr.epouvante.troc.annonce;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fr.epouvante.troc.annonce.moderation.DetecteurCoordonnees;
import fr.epouvante.troc.annonce.moderation.ModerationAutomatique;
import fr.epouvante.troc.evenement.EvenementAnnoncePubliee;
import fr.epouvante.troc.outbox.Outbox;
import io.micrometer.core.instrument.MeterRegistry;

/** Cas d'utilisation des annonces : proposer (US-02, US-03) et consulter (US-01). */
@Service
public class ServiceAnnonces {

    /** Plus récentes d'abord ; l'identifiant départage deux annonces publiées au même instant (pagination stable). */
    private static final Sort ORDRE_PUBLICATION = Sort.by(Sort.Order.desc("publieeLe"), Sort.Order.asc("id"));

    private final AnnonceRepository depot;
    private final DetecteurCoordonnees detecteur;
    private final ModerationAutomatique moderation;
    private final Outbox outbox;
    private final MeterRegistry metriques;
    private final Clock horloge;

    public ServiceAnnonces(AnnonceRepository depot, DetecteurCoordonnees detecteur, ModerationAutomatique moderation,
        Outbox outbox, MeterRegistry metriques, Clock horloge) {
        this.depot = depot;
        this.detecteur = detecteur;
        this.moderation = moderation;
        this.outbox = outbox;
        this.metriques = metriques;
        this.horloge = horloge;
    }

    /**
     * Propose une annonce : refus si elle contient des coordonnées, sinon modération automatique.
     * Une annonce publiée et son événement {@code annonce.publiee} sont enregistrés dans la même transaction.
     *
     * @throws CoordonneesInterditesException si le titre, la description ou la contrepartie contient des coordonnées
     */
    @Transactional
    public Annonce proposer(String auteur, ContenuAnnonce contenu) {
        List<String> champsAvecCoordonnees = champsAvecCoordonnees(contenu);
        if (!champsAvecCoordonnees.isEmpty()) {
            metriques.counter("troc.annonces.refusees", "motif", "coordonnees").increment();
            throw new CoordonneesInterditesException(champsAvecCoordonnees);
        }
        boolean aVerifier = moderation.contientUnTermeSensible(contenu.titre(), contenu.description(), contenu.contrepartie());
        Instant maintenant = horloge.instant();
        Annonce annonce = depot.save(Annonce.proposer(auteur, contenu, aVerifier, maintenant));
        if (annonce.estPubliee()) {
            UUID idEvenement = UUID.randomUUID();
            outbox.enregistrer(idEvenement, EvenementAnnoncePubliee.TYPE, annonce.getId().toString(),
                new EvenementAnnoncePubliee(idEvenement, EvenementAnnoncePubliee.VERSION_SCHEMA, maintenant, annonce.getId(),
                    annonce.getTitre(), annonce.getCategorie(), annonce.getType(), annonce.getAuteur()));
        }
        metriques.counter("troc.annonces.proposees", "statut", annonce.getStatut().name()).increment();
        return annonce;
    }

    /** Annonces publiées, éventuellement d'une seule catégorie, des plus récentes aux plus anciennes. */
    @Transactional(readOnly = true)
    public Page<Annonce> consulter(Optional<Categorie> categorie, int page, int taille) {
        Pageable pagination = PageRequest.of(page, taille, ORDRE_PUBLICATION);
        return categorie
            .map(filtre -> depot.findByStatutAndCategorie(StatutAnnonce.PUBLIEE, filtre, pagination))
            .orElseGet(() -> depot.findByStatut(StatutAnnonce.PUBLIEE, pagination));
    }

    /** Une annonce non publiée (à vérifier, refusée, retirée) n'existe pas pour le public. */
    @Transactional(readOnly = true)
    public Optional<Annonce> publiee(UUID id) {
        return depot.findByIdAndStatut(id, StatutAnnonce.PUBLIEE);
    }

    private List<String> champsAvecCoordonnees(ContenuAnnonce contenu) {
        List<String> champs = new ArrayList<>();
        if (detecteur.contientDesCoordonnees(contenu.titre())) {
            champs.add("titre");
        }
        if (detecteur.contientDesCoordonnees(contenu.description())) {
            champs.add("description");
        }
        if (detecteur.contientDesCoordonnees(contenu.contrepartie())) {
            champs.add("contrepartie");
        }
        return champs;
    }
}
