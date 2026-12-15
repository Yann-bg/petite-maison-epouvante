package fr.epouvante.troc.annonce;

import java.util.List;

/** Une annonce contient des coordonnées personnelles (ENF-02) : refus immédiat, rien n'est enregistré. */
public class CoordonneesInterditesException extends RuntimeException {

    private final transient List<String> champs;

    public CoordonneesInterditesException(List<String> champs) {
        super("coordonnées interdites dans : " + String.join(", ", champs));
        this.champs = List.copyOf(champs);
    }

    /** @return les champs qui contiennent des coordonnées, dans l'ordre du formulaire */
    public List<String> champs() {
        return champs;
    }
}
