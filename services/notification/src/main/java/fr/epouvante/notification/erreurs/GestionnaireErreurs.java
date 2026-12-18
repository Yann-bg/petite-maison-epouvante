package fr.epouvante.notification.erreurs;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import tools.jackson.core.JacksonException;

/**
 * Erreurs au format <i>Problem Details</i> (RFC 9457, {@code application/problem+json}).
 * Les réponses indiquent les champs fautifs mais ne divulguent jamais de détail interne (pile d'appels,
 * requête SQL, classe Java) : ces informations restent dans les journaux et les traces.
 */
@RestControllerAdvice
public class GestionnaireErreurs extends ResponseEntityExceptionHandler {

    private static final String REQUETE_INVALIDE = "requête invalide";

    /** Bean Validation : un message par champ fautif, par exemple {@code {"categories": "obligatoire"}}. */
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
                // Dernier nom de propriété du chemin : pour {"categories":["CUISINE"]} le chemin est
                // categories -> [1] ; l'erreur est rapportée sur « categories », pas sur l'indice.
                List<JacksonException.Reference> chemin = jackson.getPath();
                for (JacksonException.Reference reference : chemin.reversed()) {
                    if (reference.getPropertyName() != null) {
                        return Optional.of(reference.getPropertyName());
                    }
                }
                return Optional.empty();
            }
        }
        return Optional.empty();
    }
}
