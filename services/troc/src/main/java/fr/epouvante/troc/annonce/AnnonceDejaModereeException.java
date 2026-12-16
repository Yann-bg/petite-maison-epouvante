package fr.epouvante.troc.annonce;

/**
 * Seule une annonce {@code A_VERIFIER} peut être validée ou refusée (US-04). Une annonce déjà publiée,
 * refusée ou retirée a été traitée, par la modération automatique ou par un autre modérateur : la décision
 * n'est jamais écrasée.
 */
public class AnnonceDejaModereeException extends RuntimeException {

    private final StatutAnnonce statut;

    public AnnonceDejaModereeException(StatutAnnonce statut) {
        super("annonce déjà traitée : statut " + statut);
        this.statut = statut;
    }

    /** @return le statut actuel de l'annonce, résultat de la décision déjà prise */
    public StatutAnnonce statut() {
        return statut;
    }
}
