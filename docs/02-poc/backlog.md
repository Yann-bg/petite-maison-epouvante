# Backlog du POC : troc communautaire

Les critères d'acceptation sont rédigés en **Gherkin**. Ils sont automatisés tels quels (Cucumber) et exécutés dans la CI : un critère d'acceptation non respecté bloque la fusion (contrôle « Verdict »).

## Règles métier

| Règle | Détail |
|---|---|
| Annonce | Titre (5 à 80 caractères), description (20 à 2 000), type `ECHANGE` ou `DON`, catégorie, état (`NEUF`, `TRES_BON`, `BON`, `USAGE`) ; pour un échange, contrepartie recherchée (optionnelle) |
| Catégories | Liste fermée, communes aux annonces et aux centres d'intérêt : `FIGURINES`, `FILMS`, `BD_COMICS`, `JEUX_DE_SOCIETE`, `FANZINE`, `AFFICHES`, `GOODIES`, `LIVRES` |
| Coordonnées interdites | Une adresse e-mail, un numéro de téléphone ou un lien dans le titre ou la description entraîne un refus immédiat (400). Les échanges passent par la plateforme. |
| Modération automatique | Si aucun terme sensible n'est détecté, l'annonce passe en `PUBLIEE`. Sinon elle passe en `A_VERIFIER` et entre dans la file de modération. |
| Cycle de vie | `A_VERIFIER` → `PUBLIEE` ou `REFUSEE` (modérateur) ; `PUBLIEE` → `RETIREE` (auteur) |
| Décision de modération | Un refus est toujours motivé. Une décision prise n'est jamais modifiée. Un modérateur ne traite pas ses propres annonces (séparation des tâches). Le modérateur et la date de chaque décision sont conservés. |
| Événement | Le passage en `PUBLIEE` émet l'événement `annonce.publiee` (identifiant unique, catégorie, titre, auteur), dans la même transaction que la mise à jour de la base (pattern *transactional outbox*) |
| Notification | Une notification par membre dont les centres d'intérêt contiennent la catégorie, **sauf l'auteur**. Un même événement reçu deux fois ne crée qu'une notification (consommateur idempotent). |

## User stories

| ID | Story | Rôle | Priorité | Points |
|---|---|---|---|---|
| US-01 | Consulter les annonces publiées | Internaute | Must | 2 |
| US-02 | Proposer un goodie | Membre | Must | 5 |
| US-03 | Modération automatique d'une annonce | Système | Must | 3 |
| US-04 | Traiter la file de modération | Modérateur | Should | 3 |
| US-05 | Régler ses centres d'intérêt | Membre | Must | 2 |
| US-06 | Être notifié d'une annonce correspondant à ses centres d'intérêt | Membre | Must | 5 |
| US-07 | Consulter et marquer comme lues ses notifications | Membre | Must | 2 |

---

### US-01 : Consulter les annonces publiées

**En tant qu'** internaute, **je veux** parcourir les annonces de troc publiées, filtrées par catégorie, **afin de** découvrir les goodies disponibles sans créer de compte.

```gherkin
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
```

### US-02 : Proposer un goodie

**En tant que** membre, **je veux** publier un goodie à échanger ou à donner, **afin de** le faire circuler dans la communauté.

```gherkin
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
```

### US-03 : Modération automatique

**En tant que** modérateur, **je veux** que les annonces conformes soient publiées sans intervention et que les autres me soient soumises, **afin de** limiter le travail manuel sans laisser passer de contenu interdit.

```gherkin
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
```

### US-04 : Traiter la file de modération

**En tant que** modérateur, **je veux** valider ou refuser les annonces à vérifier, **afin de** garder un espace communautaire sain.

```gherkin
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
```

### US-05 : Régler ses centres d'intérêt

**En tant que** membre, **je veux** choisir mes catégories préférées, **afin de** recevoir uniquement les notifications qui m'intéressent.

```gherkin
Fonctionnalité: Centres d'intérêt

  Scénario: enregistrer ses centres d'intérêt
    Étant donné un membre authentifié
    Quand il choisit les centres d'intérêt "FIGURINES" et "FILMS"
    Alors ses centres d'intérêt sont "FIGURINES" et "FILMS"

  Scénario: catégorie inconnue
    Quand un membre choisit le centre d'intérêt "CUISINE"
    Alors la requête est refusée avec la réponse 400
```

### US-06 : Être notifié

**En tant que** membre, **je veux** être notifié quand une annonce publiée correspond à mes centres d'intérêt, **afin de** ne pas rater un goodie recherché.

```gherkin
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
```

### US-07 : Consulter ses notifications

**En tant que** membre, **je veux** voir mes notifications et les marquer comme lues, **afin de** suivre les nouveautés.

```gherkin
Fonctionnalité: Liste des notifications

  Scénario: consulter ses notifications
    Étant donné que "Alice" a 3 notifications dont 1 lue
    Quand elle consulte ses notifications
    Alors elle voit 3 notifications, de la plus récente à la plus ancienne, dont 2 non lues

  Scénario: les notifications sont privées
    Quand "Bruno" demande à marquer comme lue une notification d'"Alice"
    Alors la requête est refusée avec la réponse 404
```

## Définition de « terminé »

Une story est terminée quand :

- ses critères d'acceptation sont automatisés et passent dans la CI ;
- le contrôle « Verdict » est vert : Quality Gate Sonar (couverture ≥ 80 % sur le nouveau code) et aucune vulnérabilité HIGH ou CRITICAL ;
- les contrôles d'accès (401, 403) et la validation des entrées sont testés ;
- la documentation est à jour (API, ADR si décision structurante) ;
- le comportement est observable : métriques et traces visibles dans Grafana.
