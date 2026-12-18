package fr.epouvante.troc.annonce.api;

import java.net.URI;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import fr.epouvante.troc.annonce.Annonce;
import fr.epouvante.troc.annonce.Categorie;
import fr.epouvante.troc.annonce.ServiceAnnonces;
import fr.epouvante.troc.annonce.api.dto.AnnonceCreee;
import fr.epouvante.troc.annonce.api.dto.AnnoncePublique;
import fr.epouvante.troc.annonce.api.dto.NouvelleAnnonce;
import fr.epouvante.troc.annonce.api.dto.PageAnnonces;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** API REST des annonces de troc. Contrôle d'accès : voir {@code ConfigurationSecurite}. */
@RestController
@RequestMapping("/api/troc/annonces")
public class AnnonceController {

    /** Borne la taille d'une page : une requête ne peut pas demander toute la base (déni de service). */
    static final int TAILLE_MAX = 50;

    private final ServiceAnnonces service;

    public AnnonceController(ServiceAnnonces service) {
        this.service = service;
    }

    /** US-01 : annonces publiées, publiques, filtrables par catégorie. */
    @GetMapping
    public PageAnnonces consulter(
        @RequestParam Optional<Categorie> categorie,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(TAILLE_MAX) int taille) {
        return PageAnnonces.de(service.consulter(categorie, page, taille));
    }

    /** Une annonce publiée ; 404 si elle n'existe pas ou n'est pas (ou plus) publiée. */
    @GetMapping("/{id}")
    public ResponseEntity<AnnoncePublique> consulter(@PathVariable UUID id) {
        return ResponseEntity.of(service.publiee(id).map(AnnoncePublique::de));
    }

    /** US-02 et US-03 : un membre propose une annonce ; l'auteur est l'identifiant ({@code sub}) du jeton. */
    @PostMapping
    public ResponseEntity<AnnonceCreee> proposer(@AuthenticationPrincipal Jwt jeton, @Valid @RequestBody NouvelleAnnonce annonce) {
        Annonce creee = service.proposer(jeton.getSubject(), annonce.enContenu());
        URI emplacement = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(creee.getId()).toUri();
        return ResponseEntity.created(emplacement).body(AnnonceCreee.de(creee));
    }
}
