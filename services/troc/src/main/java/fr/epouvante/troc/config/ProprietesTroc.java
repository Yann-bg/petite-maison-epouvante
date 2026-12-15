package fr.epouvante.troc.config;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Réglages métier du service (préfixe {@code troc}), vérifiés au démarrage : une erreur de configuration l'arrête. */
@Validated
@ConfigurationProperties("troc")
public record ProprietesTroc(@Valid @NotNull Moderation moderation, @Valid @NotNull Outbox outbox) {

    /** @param termesSensibles termes qui envoient une annonce en file de modération */
    public record Moderation(@NotNull List<String> termesSensibles) {
    }

    /**
     * @param intervalle délai entre deux passages du relais
     * @param purge      expression cron de la purge des événements publiés
     * @param tailleLot  nombre maximal d'événements publiés par passage
     * @param delaiEnvoi attente maximale de l'accusé de réception de Kafka
     * @param retention  conservation des événements publiés
     */
    public record Outbox(
        @NotNull Duration intervalle,
        @NotBlank String purge,
        @Min(1) @Max(1000) int tailleLot,
        @NotNull Duration delaiEnvoi,
        @NotNull Duration retention) {
    }
}
