# language: fr
# Critères d'acceptation de US-04, repris sans modification de docs/02-poc/backlog.md
Fonctionnalité: File de modération

  Scénario: valider une annonce
    Étant donné une annonce au statut "A_VERIFIER"
    Quand un modérateur la valide
    Alors son statut devient "PUBLIEE"
    Et un événement "annonce.publiee" est émis

  Scénario: refuser une annonce
    Étant donné une annonce au statut "A_VERIFIER"
    Quand un modérateur la refuse avec le motif "objet interdit"
    Alors son statut devient "REFUSEE"

  Scénario: un membre ne peut pas modérer
    Étant donné un membre authentifié sans le rôle "MODERATEUR"
    Quand il consulte la file de modération
    Alors la requête est refusée avec la réponse 403
