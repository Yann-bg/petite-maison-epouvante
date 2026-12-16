package fr.epouvante.notification.notification;

import java.util.List;

/**
 * Une page de notifications, de la plus récente à la plus ancienne.
 *
 * @param nonLues nombre total de notifications non lues du membre (pastille de l'interface), toutes pages confondues
 */
public record PageNotifications(List<Notification> contenu, int page, int taille, long total, int pages, long nonLues) {
}
