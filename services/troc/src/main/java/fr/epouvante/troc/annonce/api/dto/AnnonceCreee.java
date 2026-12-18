package fr.epouvante.troc.annonce.api.dto;

import java.util.UUID;

import fr.epouvante.troc.annonce.Annonce;
import fr.epouvante.troc.annonce.StatutAnnonce;

/** Réponse à une proposition : {@code PUBLIEE}, ou {@code A_VERIFIER} si un modérateur doit la valider. */
public record AnnonceCreee(UUID id, StatutAnnonce statut) {

    public static AnnonceCreee de(Annonce annonce) {
        return new AnnonceCreee(annonce.getId(), annonce.getStatut());
    }
}
