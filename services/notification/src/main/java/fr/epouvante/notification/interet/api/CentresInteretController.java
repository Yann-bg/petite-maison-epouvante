package fr.epouvante.notification.interet.api;

import java.util.EnumSet;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import fr.epouvante.notification.interet.Categorie;
import fr.epouvante.notification.interet.CentresInteret;
import jakarta.validation.Valid;

/**
 * US-05 : centres d'intérêt du membre connecté. Le membre est toujours celui du jeton ({@code sub}) : aucun
 * identifiant de membre dans l'URL, donc aucun moyen de lire ou modifier ceux d'un autre.
 */
@RestController
@RequestMapping("/api/notifications/centres-interet")
public class CentresInteretController {

    private final CentresInteret centresInteret;

    public CentresInteretController(CentresInteret centresInteret) {
        this.centresInteret = centresInteret;
    }

    @GetMapping
    public CentresInteretMembre lire(@AuthenticationPrincipal Jwt jeton) {
        return CentresInteretMembre.de(centresInteret.lire(jeton.getSubject()));
    }

    @PutMapping
    public CentresInteretMembre choisir(@AuthenticationPrincipal Jwt jeton, @Valid @RequestBody ChoixCentresInteret choix) {
        EnumSet<Categorie> categories = choix.categories().isEmpty()
            ? EnumSet.noneOf(Categorie.class)
            : EnumSet.copyOf(choix.categories());
        centresInteret.remplacer(jeton.getSubject(), categories);
        return CentresInteretMembre.de(categories);
    }
}
