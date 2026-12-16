package fr.epouvante.notification.interet;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Centres d'intérêt d'un membre (US-05), identifié par le {@code sub} de son jeton Keycloak. */
@Repository
public class CentresInteret {

    private final JdbcClient sql;

    public CentresInteret(JdbcClient sql) {
        this.sql = sql;
    }

    public Set<Categorie> lire(String membre) {
        List<Categorie> categories = sql.sql("select categorie from centre_interet where membre = :membre")
            .param("membre", membre)
            .query((ligne, numero) -> Categorie.valueOf(ligne.getString("categorie")))
            .list();
        return categories.isEmpty() ? EnumSet.noneOf(Categorie.class) : EnumSet.copyOf(categories);
    }

    /**
     * Remplace les centres d'intérêt du membre. Retrait des catégories abandonnées puis ajout sans doublon
     * ({@code on conflict do nothing}) plutôt que « tout supprimer puis tout insérer » : deux requêtes
     * simultanées du même membre ne peuvent pas échouer sur la clé primaire.
     */
    @Transactional
    public void remplacer(String membre, Set<Categorie> categories) {
        if (categories.isEmpty()) {
            sql.sql("delete from centre_interet where membre = :membre").param("membre", membre).update();
            return;
        }
        List<String> noms = categories.stream().map(Categorie::name).toList();
        sql.sql("delete from centre_interet where membre = :membre and categorie not in (:categories)")
            .param("membre", membre)
            .param("categories", noms)
            .update();
        for (String categorie : noms) {
            sql.sql("""
                    insert into centre_interet (membre, categorie) values (:membre, :categorie)
                    on conflict (membre, categorie) do nothing
                    """)
                .param("membre", membre)
                .param("categorie", categorie)
                .update();
        }
    }
}
