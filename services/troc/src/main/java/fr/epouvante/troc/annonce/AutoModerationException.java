package fr.epouvante.troc.annonce;

/**
 * Séparation des tâches : un modérateur ne décide pas du sort de sa propre annonce. Sans cette règle, un
 * modérateur pourrait publier lui-même une annonce que la modération automatique a retenue.
 */
public class AutoModerationException extends RuntimeException {

    public AutoModerationException() {
        super("un modérateur ne peut pas traiter sa propre annonce");
    }
}
