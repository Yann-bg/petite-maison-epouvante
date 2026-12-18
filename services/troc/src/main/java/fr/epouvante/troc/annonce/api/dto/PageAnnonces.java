package fr.epouvante.troc.annonce.api.dto;

import java.util.List;

import org.springframework.data.domain.Page;

import fr.epouvante.troc.annonce.Annonce;

/** Page d'annonces publiées : format stable, indépendant de la représentation interne de Spring Data. */
public record PageAnnonces(List<AnnoncePublique> contenu, int page, int taille, long total, int pages) {

    public static PageAnnonces de(Page<Annonce> page) {
        return new PageAnnonces(page.map(AnnoncePublique::de).getContent(), page.getNumber(), page.getSize(),
            page.getTotalElements(), page.getTotalPages());
    }
}
