package fr.epouvante.troc.annonce.api.dto;

import fr.epouvante.troc.annonce.Categorie;
import fr.epouvante.troc.annonce.ContenuAnnonce;
import fr.epouvante.troc.annonce.EtatObjet;
import fr.epouvante.troc.annonce.TypeAnnonce;
import fr.epouvante.troc.annonce.api.ContrepartieReserveeAuxEchanges;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Corps de {@code POST /api/troc/annonces}. L'auteur n'en fait pas partie : il est lu dans le jeton. */
@ContrepartieReserveeAuxEchanges
public record NouvelleAnnonce(
    @NotBlank(message = "obligatoire") @Size(min = 5, max = 80, message = "entre 5 et 80 caractères") String titre,
    @NotBlank(message = "obligatoire") @Size(min = 20, max = 2000, message = "entre 20 et 2000 caractères") String description,
    @NotNull(message = "obligatoire") TypeAnnonce type,
    @NotNull(message = "obligatoire") Categorie categorie,
    @NotNull(message = "obligatoire") EtatObjet etat,
    @Size(max = 200, message = "200 caractères au plus") String contrepartie) {

    public ContenuAnnonce enContenu() {
        return new ContenuAnnonce(titre.strip(), description.strip(), type, categorie, etat,
            contrepartie == null || contrepartie.isBlank() ? null : contrepartie.strip());
    }
}
