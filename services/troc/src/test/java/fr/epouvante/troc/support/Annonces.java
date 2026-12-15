package fr.epouvante.troc.support;

/** Corps JSON d'annonces pour les tests. */
public final class Annonces {

    private Annonces() {
    }

    public static String json(String titre, String description, String type, String categorie) {
        return """
            {"titre":"%s","description":"%s","type":"%s","categorie":"%s","etat":"BON"}
            """.formatted(titre, description, type, categorie);
    }

    public static String conforme(String categorie) {
        return json("Figurine Orc édition festival", "Figurine de 30 cm, boîte d'origine, jamais déballée.", "DON", categorie);
    }
}
