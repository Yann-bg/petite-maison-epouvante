package fr.epouvante.troc.annonce;

import java.util.UUID;

/** Aucune annonce ne porte cet identifiant. */
public class AnnonceIntrouvableException extends RuntimeException {

    public AnnonceIntrouvableException(UUID id) {
        super("annonce introuvable : " + id);
    }
}
