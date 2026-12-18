package fr.epouvante.notification.notification.api;

import java.time.Clock;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import fr.epouvante.notification.notification.Notifications;
import fr.epouvante.notification.notification.PageNotifications;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** US-07 : notifications du membre connecté, de la plus récente à la plus ancienne. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final Notifications notifications;
    private final Clock horloge;

    public NotificationController(Notifications notifications, Clock horloge) {
        this.notifications = notifications;
        this.horloge = horloge;
    }

    @GetMapping
    public PageNotifications lister(@AuthenticationPrincipal Jwt jeton,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(50) int taille) {
        return notifications.lister(jeton.getSubject(), page, taille);
    }

    /**
     * Idempotent (PUT) : marquer deux fois ne change rien. Une notification d'un autre membre répond 404,
     * comme une notification inexistante : la réponse ne révèle pas qu'elle existe (OWASP API1, BOLA).
     */
    @PutMapping("/{id}/lue")
    public ResponseEntity<Void> marquerLue(@AuthenticationPrincipal Jwt jeton, @PathVariable UUID id) {
        if (!notifications.marquerLue(id, jeton.getSubject(), horloge.instant())) {
            ProblemDetail probleme = ProblemDetail.forStatus(HttpStatus.NOT_FOUND);
            probleme.setTitle("notification introuvable");
            throw new ErrorResponseException(HttpStatus.NOT_FOUND, probleme, null);
        }
        return ResponseEntity.noContent().build();
    }
}
