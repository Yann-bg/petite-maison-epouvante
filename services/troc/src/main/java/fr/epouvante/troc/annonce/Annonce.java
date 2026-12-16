package fr.epouvante.troc.annonce;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Annonce de troc. L'identifiant est attribué par l'application (UUID) : il est connu avant l'écriture
 * en base, ce qui permet de l'inscrire dans l'événement de la même transaction (outbox).
 */
@Entity
@Table(name = "annonce")
public class Annonce {

    @Id
    private UUID id;

    /** Identifiant Keycloak ({@code sub}) du membre auteur. Jamais exposé publiquement. */
    @Column(nullable = false, updatable = false)
    private String auteur;

    @Column(nullable = false, length = 80)
    private String titre;

    @Column(nullable = false, length = 2000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TypeAnnonce type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Categorie categorie;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private EtatObjet etat;

    @Column(length = 200)
    private String contrepartie;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private StatutAnnonce statut;

    @Column(name = "cree_le", nullable = false, updatable = false)
    private Instant creeLe;

    @Column(name = "publiee_le")
    private Instant publieeLe;

    /** Identifiant Keycloak ({@code sub}) du modérateur qui a validé ou refusé l'annonce (traçabilité). */
    @Column(name = "moderee_par")
    private String modereePar;

    @Column(name = "moderee_le")
    private Instant modereeLe;

    @Column(name = "motif_refus", length = 500)
    private String motifRefus;

    /** Verrouillage optimiste : deux modérateurs ne peuvent pas traiter la même annonce en même temps. */
    @Version
    private long version;

    /** Réservé à JPA. */
    protected Annonce() {
    }

    /**
     * Crée une annonce proposée par un membre.
     *
     * @param aVerifier verdict de la modération automatique : {@code true} si un terme sensible a été détecté
     * @return une annonce {@code PUBLIEE}, ou {@code A_VERIFIER} si elle doit passer par un modérateur
     */
    public static Annonce proposer(String auteur, ContenuAnnonce contenu, boolean aVerifier, Instant maintenant) {
        if (auteur == null || auteur.isBlank()) {
            throw new IllegalArgumentException("auteur obligatoire");
        }
        if (contenu.type() == TypeAnnonce.DON && contenu.contrepartie() != null) {
            throw new IllegalArgumentException("contrepartie réservée aux échanges");
        }
        Annonce annonce = new Annonce();
        annonce.id = UUID.randomUUID();
        annonce.auteur = auteur;
        annonce.titre = contenu.titre();
        annonce.description = contenu.description();
        annonce.type = contenu.type();
        annonce.categorie = contenu.categorie();
        annonce.etat = contenu.etat();
        annonce.contrepartie = contenu.contrepartie();
        annonce.creeLe = maintenant;
        if (aVerifier) {
            annonce.statut = StatutAnnonce.A_VERIFIER;
        } else {
            annonce.statut = StatutAnnonce.PUBLIEE;
            annonce.publieeLe = maintenant;
        }
        return annonce;
    }

    /**
     * US-04 : un modérateur valide une annonce retenue par la modération automatique. Elle est publiée à
     * l'instant de la décision ; l'appelant émet alors l'événement {@code annonce.publiee}.
     *
     * @throws AnnonceDejaModereeException si l'annonce n'est pas (ou plus) {@code A_VERIFIER}
     * @throws AutoModerationException     si le modérateur est l'auteur de l'annonce
     */
    public void valider(String moderateur, Instant maintenant) {
        verifierDecisionPossible(moderateur);
        statut = StatutAnnonce.PUBLIEE;
        publieeLe = maintenant;
        modereePar = moderateur;
        modereeLe = maintenant;
    }

    /**
     * US-04 : un modérateur refuse une annonce, avec un motif obligatoire. L'annonce reste invisible du public
     * et aucun événement n'est émis.
     *
     * @throws AnnonceDejaModereeException si l'annonce n'est pas (ou plus) {@code A_VERIFIER}
     * @throws AutoModerationException     si le modérateur est l'auteur de l'annonce
     */
    public void refuser(String moderateur, String motif, Instant maintenant) {
        if (motif == null || motif.isBlank()) {
            throw new IllegalArgumentException("motif de refus obligatoire");
        }
        verifierDecisionPossible(moderateur);
        statut = StatutAnnonce.REFUSEE;
        motifRefus = motif;
        modereePar = moderateur;
        modereeLe = maintenant;
    }

    private void verifierDecisionPossible(String moderateur) {
        if (moderateur == null || moderateur.isBlank()) {
            throw new IllegalArgumentException("modérateur obligatoire");
        }
        if (statut != StatutAnnonce.A_VERIFIER) {
            throw new AnnonceDejaModereeException(statut);
        }
        if (moderateur.equals(auteur)) {
            throw new AutoModerationException();
        }
    }

    public boolean estPubliee() {
        return statut == StatutAnnonce.PUBLIEE;
    }

    public UUID getId() {
        return id;
    }

    public String getAuteur() {
        return auteur;
    }

    public String getTitre() {
        return titre;
    }

    public String getDescription() {
        return description;
    }

    public TypeAnnonce getType() {
        return type;
    }

    public Categorie getCategorie() {
        return categorie;
    }

    public EtatObjet getEtat() {
        return etat;
    }

    public String getContrepartie() {
        return contrepartie;
    }

    public StatutAnnonce getStatut() {
        return statut;
    }

    public Instant getCreeLe() {
        return creeLe;
    }

    public Instant getPublieeLe() {
        return publieeLe;
    }

    public String getModereePar() {
        return modereePar;
    }

    public Instant getModereeLe() {
        return modereeLe;
    }

    public String getMotifRefus() {
        return motifRefus;
    }
}
