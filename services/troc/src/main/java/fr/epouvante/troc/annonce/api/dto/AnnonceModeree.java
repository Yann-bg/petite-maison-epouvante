package fr.epouvante.troc.annonce.api.dto;

import java.util.UUID;

import fr.epouvante.troc.annonce.Annonce;
import fr.epouvante.troc.annonce.StatutAnnonce;

/** Réponse à une décision de modération : {@code PUBLIEE} ou {@code REFUSEE}. */
public record AnnonceModeree(UUID id, StatutAnnonce statut) {

    public static AnnonceModeree de(Annonce annonce) {
        return new AnnonceModeree(annonce.getId(), annonce.getStatut());
    }
}
