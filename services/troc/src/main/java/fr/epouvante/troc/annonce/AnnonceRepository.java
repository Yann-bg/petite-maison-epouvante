package fr.epouvante.troc.annonce;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnnonceRepository extends JpaRepository<Annonce, UUID> {

    Page<Annonce> findByStatut(StatutAnnonce statut, Pageable page);

    Page<Annonce> findByStatutAndCategorie(StatutAnnonce statut, Categorie categorie, Pageable page);

    Optional<Annonce> findByIdAndStatut(UUID id, StatutAnnonce statut);

    long countByStatut(StatutAnnonce statut);
}
