package fr.epouvante.notification.evenement;

/**
 * Message qui ne respecte pas le contrat. Erreur définitive : le message part directement dans le topic de
 * rebut ({@code annonce.publiee.dlt}) sans nouvel essai, et la consommation de la partition continue.
 */
public class EvenementInvalideException extends RuntimeException {

    public EvenementInvalideException(String motif) {
        super(motif);
    }

    public EvenementInvalideException(String motif, Throwable cause) {
        super(motif, cause);
    }
}
