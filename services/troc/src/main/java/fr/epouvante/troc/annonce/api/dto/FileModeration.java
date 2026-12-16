package fr.epouvante.troc.annonce.api.dto;

import java.util.List;

import org.springframework.data.domain.Page;

import fr.epouvante.troc.annonce.Annonce;

/** Page de la file de modération, au même format que {@link PageAnnonces}. */
public record FileModeration(List<AnnonceAModerer> contenu, int page, int taille, long total, int pages) {

    public static FileModeration de(Page<Annonce> page) {
        return new FileModeration(page.map(AnnonceAModerer::de).getContent(), page.getNumber(), page.getSize(),
            page.getTotalElements(), page.getTotalPages());
    }
}
