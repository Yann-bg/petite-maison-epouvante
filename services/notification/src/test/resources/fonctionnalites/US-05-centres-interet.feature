# language: fr
# Critères d'acceptation de US-05, repris sans modification de docs/02-poc/backlog.md
Fonctionnalité: Centres d'intérêt

  Scénario: enregistrer ses centres d'intérêt
    Étant donné un membre authentifié
    Quand il choisit les centres d'intérêt "FIGURINES" et "FILMS"
    Alors ses centres d'intérêt sont "FIGURINES" et "FILMS"

  Scénario: catégorie inconnue
    Quand un membre choisit le centre d'intérêt "CUISINE"
    Alors la requête est refusée avec la réponse 400
