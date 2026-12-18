# Service notification

Centres d'intérêt des membres et notifications. Le service consomme l'événement `annonce.publiee` du service troc, crée une notification pour chaque membre intéressé (sauf l'auteur) et les sert à l'espace membre.

| | |
|---|---|
| Stories | [US-05](../../docs/02-poc/backlog.md#us-05--régler-ses-centres-dintérêt) centres d'intérêt, [US-06](../../docs/02-poc/backlog.md#us-06--être-notifié) notification, [US-07](../../docs/02-poc/backlog.md#us-07--consulter-ses-notifications) liste des notifications |
| Exigences | EF-08, EF-11, ENF-01, ENF-05, ENF-06, ENF-09 ([exigences](../../docs/02-poc/exigences.md)) |
| Pile | Java 25, Spring Boot 4.2 (Web MVC, Security, JDBC, Kafka, Actuator, OpenTelemetry), PostgreSQL 18 + Flyway, Kafka 4.4 |
| Décisions | [ADR 003](../../docs/decisions/003-evenements-outbox.md) événements et outbox, [ADR 004](../../docs/decisions/004-kafka-strimzi.md) Kafka et Strimzi, [ADR 006](../../docs/decisions/006-consommation-evenements.md) idempotence et topic de rebut |

## Organisation du code

```
fr.epouvante.notification
├── interet               Categorie, CentresInteret (US-05)
│   └── api               CentresInteretController, DTO
├── notification          Notifications (SQL), Notification, PageNotifications (US-06, US-07)
│   └── api               NotificationController
├── evenement             ConsommateurAnnonces (Kafka), LecteurEvenement (frontière de confiance),
│                         TraitementAnnoncePubliee (idempotence), PurgeEvenementsTraites
├── securite              ConvertisseurRolesKeycloak (rôles du realm → rôles Spring)
├── erreurs               GestionnaireErreurs (RFC 9457)
└── config                sécurité HTTP, politique d'erreurs Kafka, propriétés validées au démarrage
```

Persistance en SQL explicite (`JdbcClient`), sans JPA. Les deux écritures qui comptent sont propres à PostgreSQL et se lisent mieux en SQL : la diffusion `INSERT … SELECT` et la réservation `ON CONFLICT DO NOTHING`.

## API

Base : `/api/notifications`, réservée au rôle `MEMBRE`. Le membre est **toujours** celui du jeton (`sub`) : aucune URL ne contient d'identifiant de membre. Les erreurs suivent le format *Problem Details* ([RFC 9457](https://www.rfc-editor.org/rfc/rfc9457)).

| Méthode | Chemin | Réponses |
|---|---|---|
| `GET` | `/api/notifications/centres-interet` | `200` `{"categories": ["FIGURINES", "FILMS"]}` |
| `PUT` | `/api/notifications/centres-interet` | `200` centres enregistrés ; `400` catégorie inconnue, liste absente ou élément nul |
| `GET` | `/api/notifications?page=0&taille=20` | `200` page de notifications, plus récentes d'abord ; `400` `taille` hors 1..50, `page` < 0 |
| `PUT` | `/api/notifications/{id}/lue` | `204` ; `404` inexistante **ou appartenant à un autre membre** ; `400` identifiant mal formé |

Pour toutes les routes : `401` sans jeton valide (avec `WWW-Authenticate: Bearer`), `403` sans le rôle `MEMBRE`. Toute autre route est refusée (`403`).

**Choisir ses centres d'intérêt** : la liste remplace la précédente, une liste vide les retire tous, une catégorie répétée ne compte qu'une fois.

```http
PUT /api/notifications/centres-interet
Authorization: Bearer <jeton d'accès Keycloak>
Content-Type: application/json

{"categories": ["FIGURINES", "FILMS"]}
```

**Consulter ses notifications**

```json
{
  "contenu": [
    {"id": "5d1e…", "idAnnonce": "0b9c…", "titre": "Figurine Orc édition festival",
     "categorie": "FIGURINES", "creeeLe": "2026-12-16T09:00:00Z", "lue": false}
  ],
  "page": 0, "taille": 20, "total": 1, "pages": 1, "nonLues": 1
}
```

`nonLues` compte toutes les notifications non lues du membre, toutes pages confondues (pastille de l'interface). `creeeLe` est la date de publication de l'annonce : l'ordre reste stable même si un événement est relu.

**Confidentialité (OWASP API1, BOLA).** Chaque requête SQL filtre sur le destinataire. Marquer la notification d'un autre membre répond `404`, exactement comme pour une notification inexistante : la réponse ne révèle pas qu'elle existe. Marquer deux fois une notification ne change rien, et la première date de lecture est conservée.

## Consommation de `annonce.publiee`

Contrat : voir le [README du service troc](../troc/README.md#événement-annoncepubliee). Politique complète : [ADR 006](../../docs/decisions/006-consommation-evenements.md).

```mermaid
flowchart LR
    K[(annonce.publiee)] --> L[LecteurEvenement]
    L -- hors contrat --> R[(annonce.publiee.dlt)]
    L --> T{id-evenement<br/>déjà traité ?}
    T -- oui --> D[ignoré, compté doublon]
    T -- non --> N["INSERT … SELECT :<br/>une notification par membre intéressé,<br/>sauf l'auteur"]
    N --> C[offset validé]
    D --> C
```

| Réglage | Valeur | Raison |
|---|---|---|
| Groupe | `notification` | Un groupe par service abonné : un futur service (recommandations) lira le même topic sans rien changer ici (ENF-06) |
| `auto.offset.reset` | `earliest` | Un groupe nouveau lit depuis le début du topic (7 jours de rétention) : rien n'est perdu au premier déploiement |
| Validation de l'offset | après chaque message traité (`ack-mode: record`), jamais automatique | Un arrêt pendant le traitement fait relire le message, sans effet grâce à l'idempotence |
| Idempotence | `evenement_traite` (clé primaire `id_evenement`), dans la transaction métier ; unicité (destinataire, événement) en seconde barrière | Le producteur garantit « au moins une fois » |
| Erreur définitive | Message hors contrat ou contrainte violée : copié dans `annonce.publiee.dlt`, la partition continue | Un message empoisonné ne bloque pas les suivants |
| Erreur passagère | Nouvel essai sans limite, délai de 1 s doublé jusqu'à 30 s | Une panne de base ne fait perdre aucune notification |
| Concurrence | 3 fils, un par partition | Ordre conservé par annonce (clé du message) |
| Lecture tolérante | Champs inconnus ignorés ; catégorie inconnue acceptée (aucun membre ne la suit) | Le troc fait évoluer son contrat sans livraison simultanée |

`LecteurEvenement` est la **frontière de confiance** du consommateur. Il vérifie la version (1), les champs obligatoires, la cohérence entre l'en-tête `id-evenement` et le corps, et les longueurs maximales du schéma. Un message qui passerait ce contrôle mais violerait une contrainte de la base échouerait à chaque essai. Ce cas est exclu par construction, et de toute façon classé « définitif ».

## Sécurité

| Mesure | Mise en œuvre | Preuve |
|---|---|---|
| Authentification | Resource server JWT : signature RS256 (clés JWKS de Keycloak), émetteur, audience **`notification`**, expiration | `SecuriteApiIT` : jeton expiré, autre clé, **émis pour le troc**, autre émetteur, illisible → 401 |
| Autorisation | Rôle `MEMBRE` sur toute l'API ; refus par défaut | `*ControllerTest`, `SecuriteApiIT` → 403 |
| Accès aux objets | Membre lu dans le jeton, filtre sur le destinataire dans chaque requête SQL, `404` indiscernable | `NotificationControllerTest`, `NotificationsIT`, scénario « les notifications sont privées » |
| Validation des entrées | Liste fermée des catégories, pagination bornée (50), contraintes `CHECK` en base ; messages Kafka validés avant tout traitement | `CentresInteretControllerTest`, `LecteurEvenementTest` (22 cas) |
| Données | Aucune donnée personnelle hormis le `sub` Keycloak ; ni clé ni valeur de message dans les journaux (position et motif seulement) ; motif d'erreur PostgreSQL non recopié | `ConfigurationNotificationTest` |
| CSRF | Laissé actif ; requêtes `Bearer` exemptées par Spring Security ; écriture sans jeton → `401` (même mécanisme que le troc) | `CentresInteretControllerTest.unInternauteEstRefuse` |
| En-têtes, erreurs, image | Comme le service troc : `nosniff`, `DENY`, `no-store` ; aucun détail interne ; image JRE Alpine, utilisateur 10001 | `SecuriteApiIT`, Trivy |
| Kafka | En cluster : `KafkaUser` `notification`, lecture de `annonce.publiee` pour le groupe `notification`, écriture dans `annonce.publiee.dlt` seulement | manifestes Strimzi (`k8s/`) |

## Configuration

| Variable | Rôle | Valeur locale par défaut |
|---|---|---|
| `NOTIFICATION_DB_URL`, `NOTIFICATION_DB_UTILISATEUR`, `NOTIFICATION_DB_MOT_DE_PASSE` | Base PostgreSQL du service | `jdbc:postgresql://localhost:5433/notification`, `notification`, vide |
| `KAFKA_SERVEURS` | Brokers Kafka | `localhost:9092` |
| `SPRING_KAFKA_SECURITY_PROTOCOL`, `SPRING_KAFKA_PROPERTIES_SASL_MECHANISM`, `SPRING_KAFKA_PROPERTIES_SASL_JAAS_CONFIG`, `SPRING_KAFKA_SSL_TRUST_STORE_*` | En cluster : `SASL_SSL`, `SCRAM-SHA-512`, identifiants du `KafkaUser` `notification`, CA du cluster | non définies |
| `KEYCLOAK_EMETTEUR`, `KEYCLOAK_JWKS` | Émetteur attendu, clés publiques (adresse interne) | realm `epouvante` sur `localhost:8180` |
| `MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT`, `TRACES_ECHANTILLONNAGE` | Export et échantillonnage des traces | non défini, `1.0` |
| `NOTIFICATION_EVENEMENTS_RETENTION` | Mémoire de l'idempotence | `30d` |
| `NOTIFICATION_CONSOMMATION_DELAIINITIAL`, `NOTIFICATION_CONSOMMATION_DELAIMAX` | Délais entre deux essais | `1s`, `30s` |

## Observabilité

Port de gestion **8081** (sondes `/actuator/health/liveness` et `/readiness`, métriques `/actuator/prometheus`), jamais exposé par l'Ingress.

| Métrique | Signification |
|---|---|
| `notification_evenements_recus_total{resultat}` | `traite`, `doublon` (idempotence à l'œuvre), `rejete` (envoyé au rebut) |
| `notification_notifications_creees_total` | Notifications créées |
| `notification_evenements_echecs_total` | Essais échoués sur erreur passagère. **Une valeur qui croît signale une consommation bloquée** (alerte Prometheus) |
| `kafka_consumer_fetch_manager_records_lag_max` | Plus grand retard (en messages) vu par ce consommateur sur ses partitions. Vue du cluster : `kafka_consumergroup_lag_sum{consumergroup="notification"}` du composant *Extra Metrics* de Strimzi ([k8s/](../../k8s/README.md#kafka--topics-et-droits)), mesuré à 0 après le parcours complet |
| `http_server_requests_seconds` | Latence et erreurs de l'API (indicateur I3) |

**Traces de bout en bout (ENF-09).** Le consommateur lit l'en-tête W3C `traceparent` écrit par le relais du troc et démarre un span `annonce.publiee process` enfant de celui-ci. Dans Tempo, une seule trace va du `POST /api/troc/annonces` au traitement de l'événement par ce service. La propagation est faite à la main, comme côté producteur : l'observation automatique du conteneur Kafka interroge le cluster par un client d'administration, ce qui demanderait un droit Kafka supplémentaire.

## Tests

```bash
./mvnw verify        # tout : unitaires, tranches web, intégration, acceptation, couverture
./mvnw test          # unitaires et tranches web seulement (sans Docker)
```

| Niveau | Outil | Classes | Ce qui est vérifié |
|---|---|---|---|
| Unitaire | JUnit 5, AssertJ, Mockito | `*Test` (Surefire) | Lecture et validation du contrat, idempotence, propagation de la trace, classement des erreurs, motif journalisé, purge |
| Tranche web | `@WebMvcTest`, Spring Security Test | `*ControllerTest` | Contrat HTTP : codes, 401/403, validation, pagination, 404 indiscernable |
| Intégration | Testcontainers (PostgreSQL 18, Kafka 4.4) | `*IT` (Failsafe) | SQL réel (tri, pagination, compteurs, idempotence, purge) ; vérification réelle des jetons (JWKS) ; **message empoisonné** placé devant un message valide sur la même partition ; **panne de la base** : essais comptés, aucun rebut, traitement au rétablissement |
| Acceptation | Cucumber 8, Gherkin en français | `AcceptationIT` + `src/test/resources/fonctionnalites/` | Les 8 scénarios de US-05 à US-07, repris **sans modification** du backlog, dont « un événement reçu deux fois » et « aucune notification perdue pendant une indisponibilité » |

**Contrat de l'événement.** `ContratAnnoncePublieeTest` fait lire par `LecteurEvenement` l'exemple de référence ([contrats/annonce.publiee/v1.json](../../contrats/annonce.publiee/v1.json)), celui auquel le troc compare ses propres messages. Toute modification du contrat relance la CI des deux services.

Dans les tests, les messages Kafka sont écrits exactement comme le relais du troc les écrit (`support/Evenements`) : topic, clé, en-têtes `id-evenement` et `type-evenement`, corps JSON version 1. Le scénario d'indisponibilité arrête réellement le consommateur Kafka du service : il quitte le groupe, l'événement est publié pendant l'arrêt, puis le consommateur redémarre depuis l'offset validé.

Contrôle par mutation : l'exclusion de l'auteur a été retirée volontairement de la requête de diffusion, et le scénario « l'auteur n'est pas notifié de sa propre annonce » a bien échoué.

Rapports : `target/site/jacoco/` (couverture, transmise à Sonar), `target/cucumber/rapport.html` (acceptation).

## Lancement local

```bash
./mvnw spring-boot:test-run   # PostgreSQL, Kafka (topics créés) et Grafana LGTM démarrés dans Docker
```

Keycloak est lancé à part. Le port 8080 est aussi celui du troc par défaut : pour lancer les deux services côte à côte, ajoutez `-Dspring-boot.run.arguments=--server.port=8082,--management.server.port=8083`. Image : `docker build -t notification:local services/notification`.
