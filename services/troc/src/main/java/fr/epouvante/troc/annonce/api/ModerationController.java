package fr.epouvante.troc.annonce.api;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import fr.epouvante.troc.annonce.ServiceAnnonces;
import fr.epouvante.troc.annonce.api.dto.AnnonceModeree;
import fr.epouvante.troc.annonce.api.dto.DemandeRefus;
import fr.epouvante.troc.annonce.api.dto.FileModeration;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * US-04 : file de modération, réservée au rôle {@code MODERATEUR} (voir {@code ConfigurationSecurite}).
 * Le modérateur est toujours celui du jeton ({@code sub}), jamais une donnée de la requête.
 */
@RestController
@RequestMapping("/api/troc/moderation/annonces")
public class ModerationController {

    private final ServiceAnnonces service;

    public ModerationController(ServiceAnnonces service) {
        this.service = service;
    }

    /** Annonces à vérifier, des plus anciennes aux plus récentes. */
    @GetMapping
    public FileModeration file(
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(AnnonceController.TAILLE_MAX) int taille) {
        return FileModeration.de(service.fileDeModeration(page, taille));
    }

    /** Publie l'annonce et émet {@code annonce.publiee}. */
    @PostMapping("/{id}/validation")
    public AnnonceModeree valider(@AuthenticationPrincipal Jwt jeton, @PathVariable UUID id) {
        return AnnonceModeree.de(service.valider(id, jeton.getSubject()));
    }

    /** Refuse l'annonce avec un motif ; elle reste invisible du public. */
    @PostMapping("/{id}/refus")
    public AnnonceModeree refuser(@AuthenticationPrincipal Jwt jeton, @PathVariable UUID id,
        @Valid @RequestBody DemandeRefus refus) {
        return AnnonceModeree.de(service.refuser(id, jeton.getSubject(), refus.motifNettoye()));
    }
}
