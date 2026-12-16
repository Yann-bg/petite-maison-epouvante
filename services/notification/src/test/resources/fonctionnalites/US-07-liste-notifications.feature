# language: fr
# Critères d'acceptation de US-07, repris sans modification de docs/02-poc/backlog.md
Fonctionnalité: Liste des notifications

  Scénario: consulter ses notifications
    Étant donné que "Alice" a 3 notifications dont 1 lue
    Quand elle consulte ses notifications
    Alors elle voit 3 notifications, de la plus récente à la plus ancienne, dont 2 non lues

  Scénario: les notifications sont privées
    Quand "Bruno" demande à marquer comme lue une notification d'"Alice"
    Alors la requête est refusée avec la réponse 404
