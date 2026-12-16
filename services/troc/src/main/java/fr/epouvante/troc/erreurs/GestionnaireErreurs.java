package fr.epouvante.troc.erreurs;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import fr.epouvante.troc.annonce.AnnonceDejaModereeException;
import fr.epouvante.troc.annonce.AnnonceIntrouvableException;
import fr.epouvante.troc.annonce.AutoModerationException;
import fr.epouvante.troc.annonce.CoordonneesInterditesException;
import tools.jackson.core.JacksonException;

/**
 * Erreurs au format <i>Problem Details</i> (RFC 9457, {@code application/problem+json}).
 * Les réponses indiquent les champs fautifs mais ne divulguent jamais de détail interne (pile d'appels,
 * requête SQL, classe Java) : ces informations restent dans les journaux et les traces.
 */
@RestControllerAdvice
public class GestionnaireErreurs extends ResponseEntityExceptionHandler {

    private static final String REQUETE_INVALIDE = "requête invalide";

    @ExceptionHandler(CoordonneesInterditesException.class)
    ProblemDetail coordonneesInterdites(CoordonneesInterditesException exception) {
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
            "Les échanges passent par la plateforme : retirez e-mail, numéro de téléphone et liens.");
        probleme.setTitle("coordonnées interdites");
        probleme.setProperty("champs", exception.champs());
        return probleme;
    }

    @ExceptionHandler(AnnonceIntrouvableException.class)
    ProblemDetail annonceIntrouvable() {
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,
            "Aucune annonce ne porte cet identifiant.");
        probleme.setTitle("annonce introuvable");
        return probleme;
    }

    /** US-04 : une décision n'est jamais écrasée ; le statut actuel indique celle qui a été prise. */
    @ExceptionHandler(AnnonceDejaModereeException.class)
    ProblemDetail annonceDejaModeree(AnnonceDejaModereeException exception) {
        ProblemDetail probleme = dejaTraitee("Cette annonce n'est plus à vérifier : la décision prise est conservée.");
        probleme.setProperty("statut", exception.statut());
        return probleme;
    }

    /**
     * Deux modérateurs ont traité la même annonce au même moment : le verrouillage optimiste ({@code @Version})
     * annule la seconde décision. Le détail ne recopie pas le message de l'exception (classe, identifiant).
     */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ProblemDetail decisionConcurrente() {
        return dejaTraitee("Un autre modérateur vient de traiter cette annonce.");
    }

    @ExceptionHandler(AutoModerationException.class)
    ProblemDetail autoModeration() {
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN,
            "Un modérateur ne traite pas ses propres annonces : un autre modérateur doit décider.");
        probleme.setTitle("auto-modération interdite");
        return probleme;
    }

    private static ProblemDetail dejaTraitee(String detail) {
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail);
        probleme.setTitle("annonce déjà traitée");
        return probleme;
    }

    /** Bean Validation : un message par champ fautif, par exemple {@code {"categorie": "obligatoire"}}. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
        HttpHeaders enTetes, HttpStatusCode statut, WebRequest requete) {
        Map<String, String> champs = new LinkedHashMap<>();
        for (FieldError erreur : exception.getBindingResult().getFieldErrors()) {
            champs.putIfAbsent(erreur.getField(), erreur.getDefaultMessage());
        }
        return probleme(exception, "un ou plusieurs champs sont invalides", champs, enTetes, statut, requete);
    }

    /** JSON illisible, ou valeur hors liste (catégorie inconnue) : le champ est retrouvé dans le chemin Jackson. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException exception,
        HttpHeaders enTetes, HttpStatusCode statut, WebRequest requete) {
        Optional<String> champ = champEnErreur(exception);
        return champ
            .map(nom -> probleme(exception, "valeur non reconnue pour " + nom, Map.of(nom, "valeur non reconnue"),
                enTetes, statut, requete))
            .orElseGet(() -> probleme(exception, "corps de requête illisible", null, enTetes, statut, requete));
    }

    private ResponseEntity<Object> probleme(Exception exception, String detail, Map<String, String> champs,
        HttpHeaders enTetes, HttpStatusCode statut, WebRequest requete) {
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(statut, detail);
        probleme.setTitle(REQUETE_INVALIDE);
        if (champs != null) {
            probleme.setProperty("champs", champs);
        }
        return handleExceptionInternal(exception, probleme, enTetes, statut, requete);
    }

    private static Optional<String> champEnErreur(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof JacksonException jackson) {
                List<JacksonException.Reference> chemin = jackson.getPath();
                return chemin.isEmpty()
                    ? Optional.empty()
                    : Optional.ofNullable(chemin.getLast().getPropertyName());
            }
        }
        return Optional.empty();
    }
}
