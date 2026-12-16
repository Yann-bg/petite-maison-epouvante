# Service troc

Annonces de troc (échange ou don) entre membres, modération automatique puis manuelle, publication de l'événement `annonce.publiee`.

| | |
|---|---|
| Stories | [US-01](../../docs/02-poc/backlog.md#us-01--consulter-les-annonces-publiées) consultation publique, [US-02](../../docs/02-poc/backlog.md#us-02--proposer-un-goodie) publication, [US-03](../../docs/02-poc/backlog.md#us-03--modération-automatique) modération automatique, [US-04](../../docs/02-poc/backlog.md#us-04--traiter-la-file-de-modération) file de modération |
| Exigences | EF-06, EF-10, EF-15, ENF-01, ENF-02, ENF-05, ENF-09 ([exigences](../../docs/02-poc/exigences.md)) |
| Pile | Java 25, Spring Boot 4.2 (Web MVC, Security, Data JPA, Kafka, Actuator, OpenTelemetry), PostgreSQL 18 + Flyway, Kafka 4.4 |
| Décisions | [ADR 003](../../docs/decisions/003-evenements-outbox.md) événements et outbox, [ADR 004](../../docs/decisions/004-kafka-strimzi.md) Kafka et Strimzi |

## Organisation du code

```
fr.epouvante.troc
├── annonce               domaine : Annonce (cycle de vie, décision du modérateur), statuts, catégories,
│   │                     ServiceAnnonces (cas d'utilisation)
│   ├── moderation        DetecteurCoordonnees (ENF-02), ModerationAutomatique (US-03)
│   └── api               AnnonceController, ModerationController (US-04), validation, DTO (contrat HTTP)
├── evenement             EvenementAnnoncePubliee (contrat Kafka, version 1)
├── outbox                Outbox, RelaisOutbox, PropagationTrace (transactional outbox)
├── securite              ConvertisseurRolesKeycloak (rôles du realm → rôles Spring)
├── erreurs               GestionnaireErreurs (RFC 9457)
└── config                sécurité HTTP, assemblage, propriétés validées au démarrage
```

## API

Base : `/api/troc/annonces`. Erreurs au format *Problem Details* ([RFC 9457](https://www.rfc-editor.org/rfc/rfc9457)), `application/problem+json`.

| Méthode | Chemin | Accès | Réponses |
|---|---|---|---|
| `GET` | `/api/troc/annonces?categorie=FIGURINES&page=0&taille=20` | public | `200` page d'annonces publiées, plus récentes d'abord ; `400` catégorie inconnue, `taille` hors 1..50, `page` < 0 |
| `GET` | `/api/troc/annonces/{id}` | public | `200` annonce publiée ; `404` inexistante ou non publiée |
| `POST` | `/api/troc/annonces` | rôle `MEMBRE` | `201` + `Location`, statut `PUBLIEE` ou `A_VERIFIER` ; `400` validation ou coordonnées ; `401` sans jeton valide ; `403` sans le rôle |

Toute autre route est refusée (`403`) : refus par défaut.

**Proposer une annonce**

```http
POST /api/troc/annonces
Authorization: Bearer <jeton d'accès Keycloak>
Content-Type: application/json

{"titre": "Figurine Orc édition festival", "description": "Figurine de 30 cm, boîte d'origine, jamais déballée.",
 "type": "DON", "categorie": "FIGURINES", "etat": "NEUF"}
```

```http
HTTP/1.1 201 Created
Location: https://…/api/troc/annonces/0b9c…

{"id": "0b9c…", "statut": "PUBLIEE"}
```

| Champ | Règle |
|---|---|
| `titre` | obligatoire, 5 à 80 caractères |
| `description` | obligatoire, 20 à 2 000 caractères |
| `type` | `ECHANGE` ou `DON` |
| `categorie` | `FIGURINES`, `FILMS`, `BD_COMICS`, `JEUX_DE_SOCIETE`, `FANZINE`, `AFFICHES`, `GOODIES`, `LIVRES` |
| `etat` | `NEUF`, `TRES_BON`, `BON`, `USAGE` |
| `contrepartie` | facultative, 200 caractères au plus, **uniquement pour un échange** |

**Refus pour coordonnées** (e-mail, y compris « arobase » ou « (at) », téléphone français ou international, lien ou nom de domaine), dans le titre, la description ou la contrepartie :

```json
{"type": "about:blank", "title": "coordonnées interdites", "status": 400,
 "detail": "Les échanges passent par la plateforme : retirez e-mail, numéro de téléphone et liens.",
 "instance": "/api/troc/annonces", "champs": ["description"]}
```

**Refus pour validation** : `{"title": "requête invalide", "status": 400, "champs": {"categorie": "obligatoire"}}`.

L'auteur n'apparaît jamais dans les réponses publiques (minimisation des données). Il est lu dans le jeton (`sub`), jamais dans le corps de la requête.

### File de modération (US-04)

Base : `/api/troc/moderation/annonces`, réservée au rôle `MODERATEUR`. Le modérateur est toujours celui du jeton (`sub`).

| Méthode | Chemin | Réponses |
|---|---|---|
| `GET` | `/api/troc/moderation/annonces?page=0&taille=20` | `200` annonces `A_VERIFIER`, **plus anciennes d'abord** (premières arrivées, premières traitées) ; `400` `taille` hors 1..50, `page` < 0 |
| `POST` | `/api/troc/moderation/annonces/{id}/validation` | `200` `{"id": "…", "statut": "PUBLIEE"}`, l'événement `annonce.publiee` est émis |
| `POST` | `/api/troc/moderation/annonces/{id}/refus` | `200` `{"id": "…", "statut": "REFUSEE"}` ; `400` motif absent, vide ou de plus de 500 caractères |

Erreurs communes : `401` sans jeton valide (y compris une écriture sans jeton, voir CSRF), `403` sans le rôle `MODERATEUR`, `400` identifiant mal formé, et :

| Cas | Réponse | `title` |
|---|---|---|
| Annonce inexistante | `404` | `annonce introuvable` |
| Annonce qui n'est pas (ou plus) `A_VERIFIER` : déjà validée, refusée, publiée automatiquement | `409`, avec le statut actuel (`"statut": "REFUSEE"`) | `annonce déjà traitée` |
| Deux modérateurs décident en même temps : le second est refusé par le verrouillage optimiste (`@Version`) | `409` | `annonce déjà traitée` |
| Le modérateur est l'auteur de l'annonce | `403` | `auto-modération interdite` |

```http
POST /api/troc/moderation/annonces/0b9c…/refus
Authorization: Bearer <jeton d'accès d'un modérateur>
Content-Type: application/json

{"motif": "objet interdit"}
```

La file montre tout le contenu à juger (titre, description, type, catégorie, état, contrepartie, date de proposition), **sans l'auteur** : le modérateur juge le contenu, pas la personne.

Règles :
- une décision n'est **jamais écrasée** : seule une annonce `A_VERIFIER` peut être validée ou refusée ;
- **un refus est toujours motivé** (500 caractères au plus) ; le motif est conservé pour une future information de l'auteur ;
- **séparation des tâches** : un modérateur ne traite pas ses propres annonces. Sans cette règle, un modérateur pourrait publier lui-même ce que la modération automatique a retenu ;
- **traçabilité** : chaque décision enregistre le modérateur (`moderee_par`) et sa date (`moderee_le`) ;
- une annonce validée est publiée à l'instant de la décision (`publieeLe`) et son événement est enregistré **dans la même transaction** que le changement de statut, exactement comme une publication automatique.

Les contraintes de la base doublent ces règles (migration `V3__moderation.sql`) : un refus sans motif, un motif sans refus, une décision sans date ou une auto-modération sont refusés même par une requête SQL directe.

## Événement `annonce.publiee`

Émis quand une annonce passe au statut `PUBLIEE`, directement (modération automatique) ou sur décision d'un modérateur, par *transactional outbox* ([ADR 003](../../docs/decisions/003-evenements-outbox.md)). Garantie : **au moins une fois**, ordre garanti par annonce.

| Élément | Valeur |
|---|---|
| Topic | `annonce.publiee` (déclaré par un `KafkaTopic` Strimzi, 3 partitions, 3 répliques, rétention 7 jours) |
| Clé | identifiant de l'annonce |
| En-têtes | `id-evenement` (UUID, pour l'idempotence du consommateur), `type-evenement`, `traceparent` (W3C) |
| Valeur | JSON UTF-8, contrat version 1 ci-dessous |

```json
{
  "idEvenement": "6f0e0c53-…",
  "version": 1,
  "survenuLe": "2026-12-15T10:00:00Z",
  "idAnnonce": "0b9c…",
  "titre": "Figurine Orc édition festival",
  "categorie": "FIGURINES",
  "typeAnnonce": "DON",
  "auteur": "<sub Keycloak de l'auteur>"
}
```

Évolution du contrat : on ajoute seulement des champs facultatifs. Un changement incompatible donne une version 2, publiée en parallèle de la version 1 tant qu'un consommateur la lit.

## Sécurité

| Mesure | Mise en œuvre | Preuve |
|---|---|---|
| Authentification | Resource server JWT : signature RS256 vérifiée avec les clés JWKS de Keycloak (adresse interne, mises en cache), émetteur, audience `troc`, expiration | `SecuriteApiIT` : jeton expiré, autre clé, autre audience, autre émetteur, illisible → 401 |
| Autorisation | Rôle `MEMBRE` (claim `realm_access.roles`) pour publier ; rôle `MODERATEUR` pour la file de modération et les décisions ; refus par défaut des autres routes | `AnnonceControllerTest`, `ModerationControllerTest`, `SecuriteApiIT`, `ModerationAnnonceIT`, scénario « un membre ne peut pas modérer » → 403 |
| Décisions de modération | Le modérateur vient du jeton, jamais de la requête ; pas d'auto-modération (403) ; décision jamais écrasée (409) ; décisions simultanées départagées par `@Version` (409) ; modérateur et date enregistrés ; contraintes `CHECK` en base | `AnnonceTest`, `ModerationAnnonceIT` (dont la décision concurrente et les contraintes SQL) |
| Validation des entrées | Bean Validation, liste fermée des catégories, taille de page bornée (50), contraintes `CHECK` en base | `AnnonceControllerTest`, migrations Flyway |
| Coordonnées interdites (ENF-02) | Expressions bornées, sans retour arrière exponentiel (ReDoS) ; texte normalisé (NFKC) pour déjouer les variantes typographiques | `DetecteurCoordonneesTest` (27 cas, dont une entrée malveillante) |
| Données | Auteur jamais exposé ; contenu des messages Kafka exclu des journaux d'erreur ; une base et un compte dédiés ; secrets par variables d'environnement | `PublicationAnnonceIT`, Gitleaks sur les rapports de test |
| En-têtes | `X-Content-Type-Options`, `X-Frame-Options: DENY`, `Cache-Control: no-store` (HSTS posé par Traefik) | `SecuriteApiIT` |
| Erreurs | Aucune pile d'appels ni détail interne dans les réponses | `GestionnaireErreurs` |
| Image | Deux étapes, JRE Alpine à jour, utilisateur 10001 non root, aucun outil de compilation | Trivy image et IaC : 0 HIGH/CRITICAL |
| Dépendances | Versions corrigées imposées pour lz4-java et snappy-java (dépendances de `kafka-clients`) | Trivy SCA : 0 HIGH/CRITICAL corrigible |

**CSRF laissé actif, sans gêner l'API.** Une attaque CSRF exploite un identifiant que le navigateur envoie de lui-même (cookie). Ici l'identité ne circule que dans l'en-tête `Authorization`, qu'un site tiers ne peut pas forger, et Spring Security exempte d'office du contrôle CSRF les requêtes `Bearer`. Le filtre n'est donc pas désactivé : défense en profondeur, et ni CodeQL (`java/spring-disabled-csrf-protection`) ni Sonar (S4502) n'ont de motif d'alerte. Une écriture qu'il refuse est forcément une requête *sans jeton* : un gestionnaire dédié lui répond `401` avec `WWW-Authenticate: Bearer` (critère de US-02) au lieu du `403` générique. Historique : une première version désactivait CSRF ; CodeQL et Sonar l'ont bloquée en revue de PR, et la correction a été écrite en TDD (`AnnonceControllerTest.unInternauteNePeutPasPublier`).

## Configuration

Toutes les valeurs propres à l'environnement viennent de variables d'environnement (ConfigMap et Secret Kubernetes).

| Variable | Rôle | Valeur locale par défaut |
|---|---|---|
| `TROC_DB_URL`, `TROC_DB_UTILISATEUR`, `TROC_DB_MOT_DE_PASSE` | Base PostgreSQL du service | `jdbc:postgresql://localhost:5432/troc`, `troc`, vide |
| `KAFKA_SERVEURS` | Brokers Kafka | `localhost:9092` |
| `SPRING_KAFKA_SECURITY_PROTOCOL`, `SPRING_KAFKA_PROPERTIES_SASL_MECHANISM`, `SPRING_KAFKA_PROPERTIES_SASL_JAAS_CONFIG`, `SPRING_KAFKA_SSL_TRUST_STORE_*` | En cluster : `SASL_SSL`, `SCRAM-SHA-512`, identifiants du `KafkaUser` `troc`, CA du cluster | non définies (en clair en local) |
| `KEYCLOAK_EMETTEUR` | Émetteur attendu (`iss`), adresse publique du realm | `http://localhost:8180/realms/epouvante` |
| `KEYCLOAK_JWKS` | Clés publiques, adresse interne de Keycloak | `…/protocol/openid-connect/certs` |
| `MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT` | Collecteur OpenTelemetry (traces OTLP) | non défini : traces non exportées |
| `TRACES_ECHANTILLONNAGE` | Part des requêtes tracées | `1.0` |
| `TROC_MODERATION_TERMESSENSIBLES_0`, `_1`… | Termes sensibles (remplacent la liste par défaut) | voir `application.yaml` |

Producteur Kafka : `acks=all`, idempotence, délais bornés (`max.block.ms=5000`, `delivery.timeout.ms=10000`).
Le test de panne a montré que, sans `max.block.ms`, un envoi pouvait bloquer 60 s en attendant les métadonnées d'un broker injoignable.

## Observabilité

Port de gestion **8081**, distinct du port applicatif 8080 et jamais exposé par l'Ingress.

| Point | Usage |
|---|---|
| `/actuator/health/liveness`, `/actuator/health/readiness` | Sondes Kubernetes |
| `/actuator/prometheus` | Métriques, collectées par Prometheus |

| Métrique | Signification |
|---|---|
| `http_server_requests_seconds` (histogramme) | Latence et erreurs par route : p95 et taux d'erreur de l'indicateur I3 |
| `troc_annonces_proposees_total{statut}` | Annonces publiées directement ou envoyées en modération |
| `troc_annonces_refusees_total{motif="coordonnees"}` | Refus pour coordonnées |
| `troc_annonces_moderees_total{decision}` | Décisions des modérateurs : `PUBLIEE` ou `REFUSEE` |
| `troc_moderation_en_attente` | Annonces dans la file de modération. **Une valeur qui croît signale un manque de modérateurs** : ces annonces restent invisibles du public |
| `troc_outbox_en_attente` | Événements pas encore publiés. **Une valeur qui croît signale un broker indisponible** (alerte Prometheus) |
| `troc_outbox_publies_total`, `troc_outbox_echecs_total` | Activité du relais |

**Traces de bout en bout (ENF-09).** Le contexte W3C de la requête HTTP est conservé avec l'événement dans l'outbox, puis restauré au moment de l'envoi. Le span de publication devient un enfant de la requête, et l'en-tête `traceparent` du message permet au service notification de poursuivre la même trace. Tempo affiche ainsi un seul parcours, du `POST` jusqu'à la notification, malgré la publication asynchrone.

## Tests

```bash
./mvnw verify        # tout : unitaires, tranche web, intégration, acceptation, couverture
./mvnw test          # unitaires et tranche web seulement (sans Docker)
```

| Niveau | Outil | Classes | Ce qui est vérifié |
|---|---|---|---|
| Unitaire | JUnit 5, AssertJ, Mockito | `*Test` (Surefire) | Règles métier : détection des coordonnées, modération automatique, cycle de vie et décisions du modérateur, outbox, relais (ordre, échec partiel), conversion des rôles |
| Tranche web | `@WebMvcTest`, Spring Security Test | `AnnonceControllerTest`, `ModerationControllerTest` | Contrat HTTP : codes, 401/403, validation, format des erreurs (404, 409, 403), absence de l'auteur |
| Intégration | Testcontainers (PostgreSQL 18, Kafka 4.4) | `*IT` (Failsafe) | Parcours HTTP → base → outbox → Kafka ; vérification réelle des jetons (JWKS) ; **panne de Kafka** : la publication répond sans attendre le broker, l'événement est livré à son retour ; **modération** (`ModerationAnnonceIT`) : ordre de la file, événement émis au nom de l'auteur, refus sans événement, décision non écrasable, auto-modération, **décisions simultanées**, contraintes SQL, noms des métriques exposées à Prometheus |
| Acceptation | Cucumber 8, Gherkin en français | `AcceptationIT` + `src/test/resources/fonctionnalites/` | Les 14 scénarios de US-01 à US-04, repris **sans modification** du backlog |

État au 16/12/2026 : 114 tests unitaires et de tranche web, 35 tests d'intégration et d'acceptation, tous verts. Couverture des lignes des classes modifiées par US-04 : 99,5 % (JaCoCo).

**Décisions simultanées.** `ModerationAnnonceIT.deuxDecisionsSimultaneesNeSontPasAppliqueesToutesLesDeux` rejoue la course de façon déterministe. Une validation lit l'annonce encore `A_VERIFIER`, puis un refus est validé (*commit*) par une autre transaction avant qu'elle se termine. La validation échoue alors sur le numéro de version (`ObjectOptimisticLockingFailureException`, traduite en `409`) : le refus est conservé, et l'événement de la validation annulée n'est jamais écrit dans l'outbox.

**Contrôle par mutation (US-04).** Dix défauts ont été introduits un par un dans le code, puis les tests relancés. Les dix ont été détectés :

| Mutation | Test qui échoue |
|---|---|
| La validation n'émet plus l'événement | scénario « valider une annonce » |
| La validation ne change plus le statut | scénario « valider une annonce » |
| Le refus ne change plus le statut | scénario « refuser une annonce » |
| La file est ouverte au rôle `MEMBRE` | scénario « un membre ne peut pas modérer » |
| L'événement porte le modérateur au lieu de l'auteur (notification aurait notifié l'auteur) | `ServiceAnnoncesTest.valideUneAnnonceEtEmetLEvenementAuNomDeSonAuteur` |
| Auto-modération permise | `AnnonceTest.unModerateurNeTraitePasSaPropreAnnonce` |
| Une décision prise peut être remplacée | `AnnonceTest.uneAnnonceDejaPublieeNePeutPlusEtreModeree`, `uneAnnonceRefuseeNePeutPasEtreValideeEnsuite` |
| Refus sans motif accepté | `AnnonceTest.unRefusSansMotifEstImpossible` |
| File triée des plus récentes aux plus anciennes | `ServiceAnnoncesTest.presenteLaFileDeModerationDesPlusAnciennesAuxPlusRecentes` |
| Conflit de version non traduit en `409` | `ModerationControllerTest.deuxDecisionsSimultaneesSontEnConflit` |

**Contrat de l'événement.** `PublicationAnnonceIT` compare le message réellement écrit dans Kafka à l'exemple de référence partagé avec le consommateur ([contrats/annonce.publiee/v1.json](../../contrats/annonce.publiee/v1.json)) : mêmes champs, mêmes types, mêmes formats. Un champ ajouté ou renommé sans mise à jour du contrat casse le build.

Les jetons de test sont signés par une paire de clés RSA générée à chaque exécution. Le test publie la clé publique sur un point JWKS local, ce qui fait passer la vérification par exactement le même chemin qu'en production. Aucune clé privée n'est versionnée.

Rapports : `target/site/jacoco/` (couverture, transmise à Sonar), `target/cucumber/rapport.html` (acceptation).

## Lancement local

```bash
./mvnw spring-boot:test-run   # PostgreSQL, Kafka et Grafana LGTM démarrés dans Docker
```

Keycloak est lancé à part (voir [keycloak/](../../keycloak/)). Image : `docker build -t troc:local services/troc`.
