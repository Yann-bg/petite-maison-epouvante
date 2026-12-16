package fr.epouvante.troc.annonce.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corps de {@code POST /api/troc/moderation/annonces/{id}/refus} : un refus est toujours motivé. */
public record DemandeRefus(
    @NotBlank(message = "obligatoire") @Size(max = 500, message = "500 caractères au plus") String motif) {

    public String motifNettoye() {
        return motif.strip();
    }
}
