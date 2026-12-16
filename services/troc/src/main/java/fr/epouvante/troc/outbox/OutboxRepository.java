package fr.epouvante.troc.outbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxRepository extends JpaRepository<EvenementOutbox, UUID> {

    /**
     * Verrouille un lot d'événements en attente, du plus ancien au plus récent.
     * {@code SKIP LOCKED} : plusieurs réplicas du service relaient en parallèle sans jamais
     * se partager le même événement, et sans s'attendre mutuellement.
     */
    @Query(value = """
        select * from outbox_evenement
        where publie_le is null
        order by cree_le, id
        limit :taille
        for update skip locked
        """, nativeQuery = true)
    List<EvenementOutbox> verrouillerEnAttente(@Param("taille") int taille);

    long countByPublieLeIsNull();

    @Modifying
    @Query("delete from EvenementOutbox e where e.publieLe < :limite")
    int purgerPubliesAvant(@Param("limite") Instant limite);
}
