package fr.epouvante.notification.notification;

import java.time.Instant;
import java.util.UUID;

/** Notification telle que son destinataire la consulte. */
public record Notification(UUID id, UUID idAnnonce, String titre, String categorie, Instant creeeLe, boolean lue) {
}
