# language: fr
# Critères d'acceptation de US-03, repris sans modification de docs/02-poc/backlog.md
Fonctionnalité: Modération automatique

  Scénario: annonce contenant un terme sensible
    Étant donné que le terme "contrefaçon" est dans la liste des termes sensibles
    Quand un membre propose une annonce dont le titre contient "contrefaçon"
    Alors l'annonce est créée avec le statut "A_VERIFIER"
    Et aucun événement "annonce.publiee" n'est émis

  Scénario: annonce conforme
    Quand un membre propose une annonce sans terme sensible
    Alors l'annonce est créée avec le statut "PUBLIEE"
    Et un événement "annonce.publiee" est émis
