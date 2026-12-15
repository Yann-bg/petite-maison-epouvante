# Backlog du POC : troc communautaire

> À affiner. Les critères d'acceptation sont rédigés en Gherkin pour devenir des **tests d'acceptation exécutables** dans la CI.

## US-01 : Proposer un goodie

**En tant que** membre authentifié, **je veux** publier un goodie à échanger ou à donner, **afin de** le faire circuler dans la communauté.

```gherkin
Scénario: publication valide
  Étant donné un membre authentifié
  Quand il publie une annonce "Figurine Orc édition festival" de type "DON" dans la catégorie "FIGURINES"
  Alors l'annonce est créée (201) avec le statut "EN_MODERATION"

Scénario: accès anonyme refusé
  Étant donné un visiteur non authentifié
  Quand il publie une annonce
  Alors la requête est refusée (401)

Scénario: coordonnées personnelles refusées
  Étant donné un membre authentifié
  Quand il publie une annonce dont la description contient "06 12 34 56 78"
  Alors la requête est refusée (400) avec le motif "coordonnées interdites"
```

## US-02 : Modération automatique

**En tant que** modérateur, **je veux** que les annonces conformes soient publiées automatiquement et que les autres me soient soumises, **afin de** limiter les interventions manuelles.

*Critères à rédiger : liste de mots interdits, publication automatique si conforme, file de modération sinon, seul le rôle MODERATEUR peut valider ou refuser (403 sinon).*

## US-03 : Être notifié selon ses centres d'intérêt

**En tant que** membre, **je veux** être notifié lorsqu'une annonce publiée correspond à mes centres d'intérêt, **afin de** ne rien manquer.

*Critères à rédiger : événement émis à la publication, notification créée pour chaque membre intéressé (et pas pour les autres), pas de notification à l'auteur, liste visible dans l'espace personnel.*

## US-04 : Régler ses centres d'intérêt

*À rédiger.*
