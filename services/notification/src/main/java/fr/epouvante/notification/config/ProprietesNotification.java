package fr.epouvante.notification.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Réglages du service ({@code notification.*} dans {@code application.yaml}), vérifiés au démarrage. */
@Validated
@ConfigurationProperties("notification")
public record ProprietesNotification(@Valid @NotNull Evenements evenements, @Valid @NotNull Consommation consommation) {

    /** Mémoire des événements traités (idempotence). */
    public record Evenements(@NotNull Duration retention, @NotBlank String purge) {
    }

    /** Délais entre deux essais sur erreur passagère. */
    public record Consommation(@NotNull Duration delaiInitial, @NotNull Duration delaiMax) {
    }
}
