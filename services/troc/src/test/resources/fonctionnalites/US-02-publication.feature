# language: fr
# Critères d'acceptation de US-02, repris sans modification de docs/02-poc/backlog.md
Fonctionnalité: Publication d'une annonce

  Scénario: publication d'une annonce conforme
    Étant donné un membre authentifié
    Quand il propose en "DON" la "Figurine Orc édition festival" dans la catégorie "FIGURINES"
    Alors l'annonce est créée avec la réponse 201
    Et son statut est "PUBLIEE"

  Scénario: un internaute ne peut pas publier
    Étant donné un internaute non authentifié
    Quand il propose une annonce
    Alors la requête est refusée avec la réponse 401

  Plan du scénario: les coordonnées personnelles sont refusées
    Étant donné un membre authentifié
    Quand il propose une annonce dont la description contient "<coordonnée>"
    Alors la requête est refusée avec la réponse 400 et le motif "coordonnées interdites"

    Exemples:
      | coordonnée              |
      | 06 12 34 56 78          |
      | +33 6 12 34 56 78       |
      | fan.horreur@example.com |
      | https://exemple.fr/orc  |

  Scénario: une annonce incomplète est refusée
    Étant donné un membre authentifié
    Quand il propose une annonce sans catégorie
    Alors la requête est refusée avec la réponse 400 indiquant le champ "categorie"
