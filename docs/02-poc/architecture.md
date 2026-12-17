# Architecture

Deux vues :

1. **Architecture cible** : la plateforme complète, ses composants et leurs responsabilités, sans technologies.
2. **Architecture technique du POC** : ce qui est réellement construit, avec les technologies retenues et les mécanismes de sécurité.

Les schémas sont générés par [docs/schemas/generer.py](../schemas/generer.py). Pour les modifier, éditer le script puis lancer `powershell -ExecutionPolicy Bypass -File docs\schemas\rendre.ps1`, qui produit aussi les PNG 3840×2160 pour la soutenance.

## 1. Architecture cible

![Architecture cible de la plateforme](../images/architecture-cible.svg)

| Composant | Responsabilité |
|---|---|
| Interface web | Seul canal des internautes et des membres. Responsive, conforme RGAA, bilingue (fr/en). |
| Back-office | Outils de l'équipe : catalogue, commandes, contenus, modération. |
| Point d'entrée | Porte unique vers les domaines : routage, limitation de débit, journal des accès. Aucun domaine n'est exposé directement. |
| Identités et accès | Comptes, rôles, authentification. Délivre des jetons que chaque domaine vérifie sans le rappeler. |
| Domaines métier | Un domaine par responsabilité métier, **propriétaire exclusif de ses données**. Un domaine n'accède jamais à la base d'un autre. |
| Bus d'événements | Les domaines publient des faits métier (« article proposé », « prix modifié », « commande payée »). Les autres s'y abonnent sans connaître l'émetteur. |
| SI existant et partenaires | Stocks et caisses des 4 magasins, CRM, fournisseurs, paiement, La Poste, e-mails. Intégrés par événements plutôt que par les échanges CSV manuels actuels. |
| Socle transverse | Observabilité, gestion des incidents de sécurité, sauvegardes, hébergement dans l'UE. |

**Pourquoi cette architecture :**

- **Évolutivité (ENF-06).** Les enchères (v2), la diffusion Evil Ed (v2) et les projections du festival (v3) deviennent de nouveaux domaines abonnés au bus. On les ajoute sans modifier les domaines existants.
- **Pics de charge (ENF-04).** Chaque domaine se met à l'échelle séparément. Pendant le festival, catalogue et commandes montent en charge sans toucher à la liseuse.
- **Isolation des pannes (ENF-05).** Une panne des notifications ne bloque ni le troc ni les ventes : les événements attendent dans le bus.
- **Réalisme pour l'équipe.** Avec 3 personnes au départ, on ne déploie pas 14 services dès le premier jour. Les domaines sont d'abord regroupés en quelques services, puis séparés quand la charge ou l'équipe le justifient. Le POC en sépare deux pour valider le découplage par événements.

## 2. Architecture technique du POC

![Architecture technique du POC](../images/architecture-technique.svg)

### Composants

| Composant | Technologie | Responsabilité | Sécurité |
|---|---|---|---|
| Ingress | Traefik + cert-manager | Point d'entrée unique, terminaison TLS, routage `/`, `/api/troc`, `/api/notifications` | TLS 1.3, HSTS, CSP, limitation de débit |
| Identités | Keycloak 26.8 (realm `epouvante`, [versionné et testé](../../keycloak/README.md)) | Comptes, rôles `MEMBRE` et `MODERATEUR` (composite de `MEMBRE`), émission des jetons | OIDC Authorization Code + PKCE `S256` seulement ; JWT signés RS256, 5 min, une audience par service ; 12 caractères au moins, blocage temporaire après 5 échecs |
| Frontend | Angular, servi par nginx | Interface accessible et bilingue | Aucun secret côté client (PKCE) ; conteneur non-root |
| Service troc | Spring Boot 4, Java 25 | Annonces, modération automatique et manuelle, publication des événements | Resource server : signature, émetteur, audience et rôles du JWT vérifiés ; validation des entrées |
| Broker | Kafka 4.4 (KRaft, 3 nœuds), opéré par Strimzi ([EXP-01](../../experimentations/01-kafka.md), [ADR 004](../decisions/004-kafka-strimzi.md)) | Transport de `annonce.publiee`, conservé 7 jours | Listener unique TLS + SCRAM-SHA-512 ; un `KafkaUser` par service avec ACL minimales |
| Service notification | Spring Boot 4, Java 25 | Centres d'intérêt, création et consultation des notifications | Resource server JWT ; un membre ne voit que ses notifications |
| PostgreSQL × 2 | PostgreSQL, schéma géré par Flyway | Une base par service | Un utilisateur par base, sans droits sur l'autre ; secrets Kubernetes |
| Observabilité | Prometheus, collecteur OpenTelemetry, Tempo, Grafana | Métriques, traces distribuées, tableaux de bord SLO | Namespace dédié |
| Argo CD | Argo CD | Synchronise le cluster sur `k8s/` de la branche `main` (GitOps) | Aucun accès en écriture au cluster depuis la CI |

### Protocoles

| Flux | Protocole |
|---|---|
| Navigateur → Ingress | HTTPS (TLS 1.3) |
| Authentification | OpenID Connect, Authorization Code + PKCE |
| Frontend → API | REST/JSON, jeton `Authorization: Bearer` |
| Services → Keycloak | HTTPS : récupération des clés publiques (JWKS), mises en cache |
| Troc → notification | Protocole Kafka sur TLS (SASL SCRAM-SHA-512), `acks=all` |
| Services → PostgreSQL | JDBC |
| Services → observabilité | OTLP (traces), scraping HTTP `/actuator/prometheus` (métriques) |

### Parcours : de la publication à la notification

```mermaid
sequenceDiagram
    autonumber
    actor M as Membre
    participant K as Keycloak
    participant T as Service troc
    participant DB as PostgreSQL troc
    participant B as Broker
    participant N as Service notification

    M->>K: connexion (code + PKCE)
    K-->>M: jeton d'accès (JWT)
    M->>T: POST /api/troc/annonces (Bearer JWT)
    T->>T: vérifie le JWT, valide l'annonce, modération automatique
    T->>DB: annonce PUBLIEE + événement dans la table outbox (même transaction)
    T-->>M: 201 Created
    T->>B: publie annonce.publiee (relais de l'outbox, acks=all)
    B->>N: livre annonce.publiee
    N->>N: ignore un événement déjà traité (idempotence)
    N->>N: crée une notification par membre intéressé, sauf l'auteur
```

### Défense en profondeur

| Couche | Mesure |
|---|---|
| Réseau | Seul l'Ingress est exposé ; NetworkPolicies en refus par défaut, puis flux autorisés un par un |
| Transport | TLS de bout en bout côté utilisateur ; certificats émis et renouvelés par cert-manager |
| Identité | Jetons à durée de vie courte, vérifiés localement par chaque service |
| Application | Validation des entrées, refus des coordonnées, contrôle d'accès par rôle et par propriétaire |
| Données | Une base et un compte par service, secrets hors du dépôt |
| Exécution | Conteneurs non-root, système de fichiers en lecture seule, ressources limitées ; Kyverno refuse les images non signées |
| Chaîne de livraison | SAST, SCA, secrets, IaC, DAST dans la CI ; images signées (Cosign) avec SBOM ; déploiement par Argo CD uniquement |

### Décisions à formaliser (ADR)

| ADR | Décision | Statut |
|---|---|---|
| 001 | [Keycloak comme serveur d'identité](../decisions/001-keycloak.md) | acceptée |
| 002 | [Une base de données par service](../decisions/002-base-par-service.md) | acceptée |
| 003 | [Communication par événements et transactional outbox](../decisions/003-evenements-outbox.md) | acceptée |
| 004 | [Kafka, opéré par Strimzi](../decisions/004-kafka-strimzi.md) | acceptée |
| 005 | [GitOps avec Argo CD](../decisions/005-gitops-argocd.md) | acceptée |
| 006 | [Consommation des événements : idempotence et topic de rebut](../decisions/006-consommation-evenements.md) | acceptée |
