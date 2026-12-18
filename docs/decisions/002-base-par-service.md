# ADR 002 : une base de données par service

- **Statut** : acceptée
- **Date** : 2026-12-16
- **Liée à** : [ADR 003](003-evenements-outbox.md) (événements), [k8s/](../../k8s/README.md)

## Contexte

Chaque domaine métier est propriétaire exclusif de ses données ([architecture](../02-poc/architecture.md)). Dans le POC :

- le service troc détient les annonces, leur modération et la table outbox ;
- le service notification détient les centres d'intérêt des membres et leurs notifications ;
- Keycloak détient les comptes.

Le service notification a besoin de la catégorie et du titre d'une annonce. Il les reçoit **dans l'événement** `annonce.publiee` (ADR 003) : il n'a jamais à lire la base du troc.

Exigences concernées :

- ENF-06 : ajouter un domaine sans modifier les autres ;
- sécurité : une faille dans un service ne doit pas exposer les données d'un autre ;
- disponibilité : une base saturée ou en maintenance ne doit pas arrêter un autre service.

Contraintes : une équipe de 3 personnes et un cluster Minikube d'un seul nœud.

## Options étudiées

| Critère | Base partagée, tables communes | Une instance, un schéma et un compte par service | **Un cluster PostgreSQL par service (CloudNativePG)** |
|---|---|---|---|
| Couplage du modèle de données | Fort : une migration d'un service peut casser l'autre | Faible, si les droits sont stricts | Aucun |
| Isolement en cas de compromission | ❌ un compte lit tout | Par les droits SQL (une erreur de `GRANT` suffit à le perdre) | Par le réseau **et** les comptes : la base d'un autre service est injoignable |
| Panne ou saturation | Commune à tous | Commune à tous | Limitée au service |
| Versions, sauvegardes, mises à l'échelle | Communes | Communes | Indépendantes |
| Jointures entre domaines | Possibles (et tentantes) | Possibles | Impossibles : les données circulent par événements |
| Coût | 1 instance | 1 instance | 1 instance par service (environ 105 Mio de mémoire au repos chacune, mesuré) |
| Exploitation | Manuelle | Manuelle | Opérateur : création, comptes, TLS, bascule, sauvegardes déclarés en YAML |

## Décision

**Un cluster CloudNativePG par service** : `troc-db`, `notification-db` et `keycloak-db`.

1. Chaque cluster crée sa base et un compte unique (`initdb` : base et propriétaire). L'opérateur génère le mot de passe dans un secret Kubernetes (`<cluster>-app`), qui n'apparaît pas dans le dépôt.
2. Chaque service applique son propre schéma avec Flyway, à son démarrage.
3. Les clients se connectent en `sslmode=verify-full` en vérifiant l'autorité de leur cluster (`<cluster>-ca`).
4. Une NetworkPolicy n'ouvre le port 5432 d'une base qu'au service qui la possède.
5. Un service n'a besoin d'une donnée d'un autre domaine que si elle lui parvient par un événement.

## Conséquences

- ✅ **Isolement démontré sur le cluster** ([verifier.sh](../../k8s/verifier.sh)) :
  - le troc joint sa base **[E1]** ;
  - la base de notification est bloquée pour le troc **[E2]** ;
  - la base du troc est bloquée pour notification **[E9]** et pour l'interface **[E6]**.
- ✅ Le parcours complet fonctionne sans aucun accès croisé : une annonce publiée dans la base du troc déclenche une notification enregistrée dans la base de notification **[D5, D6]**.
- ✅ Un nouveau domaine ajoute son propre cluster sans toucher aux bases existantes (ENF-06).
- ✅ La variante Minikube (`k8s/app/pme`) ramène chaque cluster à 1 instance par un simple correctif Kustomize. La variante `base` en déclare 2, une primaire et une réplique.
- ⚠️ **Coût mémoire** : 3 instances PostgreSQL au lieu d'une. Mesuré au repos : 103 à 109 Mio par instance (`kubectl top`, 16/12/2026). C'est acceptable sur le nœud de 8 Go.
- ⚠️ **Pas de transaction entre services** : la cohérence entre domaines est **à terme**. L'outbox (ADR 003) et l'idempotence du consommateur (ADR 006) le compensent.
- ⚠️ Pas de requête transverse (rapport global, recherche commune) : il faudrait une vue alimentée par les événements, le jour où le besoin existe.
- ⚠️ La réplication à 2 instances et la bascule n'ont pas été éprouvées sur un cluster d'un nœud. Sauvegardes continues (archivage WAL vers un stockage objet) non configurées dans le POC.
