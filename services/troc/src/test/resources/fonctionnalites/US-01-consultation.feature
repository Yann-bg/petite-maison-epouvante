# language: fr
# Critères d'acceptation de US-01, repris sans modification de docs/02-poc/backlog.md
Fonctionnalité: Consultation publique des annonces

  Scénario: un internaute consulte les annonces publiées
    Étant donné 2 annonces publiées et 1 annonce à vérifier
    Quand un internaute non authentifié consulte les annonces
    Alors il reçoit une réponse 200 contenant 2 annonces
    Et aucune annonce ne contient l'identifiant de son auteur

  Scénario: filtrer par catégorie
    Étant donné une annonce publiée en "FIGURINES" et une en "FILMS"
    Quand un internaute consulte les annonces de la catégorie "FIGURINES"
    Alors il reçoit uniquement l'annonce de la catégorie "FIGURINES"
