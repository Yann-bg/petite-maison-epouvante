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
}
