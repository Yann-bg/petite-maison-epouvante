# language: fr
# Critères d'acceptation de US-06, repris sans modification de docs/02-poc/backlog.md
Fonctionnalité: Notification par centre d'intérêt

  Contexte:
    Étant donné "Alice" intéressée par "FIGURINES"
    Et "Bruno" intéressé par "FILMS"

  Scénario: seuls les membres intéressés sont notifiés
    Quand "Chloé" publie une annonce dans la catégorie "FIGURINES"
    Alors "Alice" reçoit une notification mentionnant le titre de l'annonce
    Et "Bruno" ne reçoit aucune notification

  Scénario: l'auteur n'est pas notifié de sa propre annonce
    Quand "Alice" publie une annonce dans la catégorie "FIGURINES"
    Alors "Alice" ne reçoit aucune notification

  Scénario: un événement reçu deux fois ne crée qu'une notification
    Quand l'événement de publication d'une annonce "FIGURINES" est reçu deux fois
    Alors "Alice" a exactement une notification

  Scénario: aucune notification perdue pendant une indisponibilité
    Étant donné que le service de notification est arrêté
    Quand "Chloé" publie une annonce dans la catégorie "FIGURINES"
    Et que le service de notification redémarre
    Alors "Alice" reçoit une notification
