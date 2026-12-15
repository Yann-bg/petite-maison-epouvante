# ADR 004 : Kafka, opéré par Strimzi, pour les événements entre services

- **Statut** : acceptée
- **Date** : 2026-12-15
- **Expérimentation** : [EXP-01](../../experimentations/01-kafka.md)

## Contexte

Les domaines de la plateforme communiquent par événements métier (voir [architecture](../02-poc/architecture.md)). Dans le POC, le service troc publie `annonce.publiee` et le service notification le consomme. Les besoins futurs vont au-delà du POC :
- intégration du SI existant (stocks des 4 magasins, CRM), qui remplacera les échanges CSV manuels ;
- enchères (v2), où l'ordre des offres compte ;
- recommandations à partir du parcours de navigation.

Contraintes : sécurité forte (plateforme commerciale), aucune perte de notification (ENF-05), pics de charge pendant le festival (ENF-04), équipe de 3 personnes, déploiement GitOps.

## Options étudiées

| Critère | Kafka + Strimzi | Kafka en StatefulSet manuel | RabbitMQ (+ opérateur) |
|---|---|---|---|
| Modèle | Journal persistant, relecture possible | Idem | File : un message consommé disparaît |
| Rejouer l'historique (nouveau consommateur, recommandations, analytique) | ✅ Natif (rétention) | ✅ | ❌ Hors streams RabbitMQ |
| Ordre garanti | Par partition (clé = identifiant d'entité) | Idem | Par file |
| TLS, utilisateurs, ACL déclaratifs | ✅ `KafkaUser`, certificats générés et renouvelés par l'opérateur | ❌ À scripter (cas du projet de groupe : en clair, sans ACL) | ✅ Partiel (opérateur de topologie) |
| Haute disponibilité | ✅ Réplication, élection de leader automatique (mesuré : 0 perte) | À configurer et tester soi-même | ✅ Files quorum |
| Empreinte mémoire | ≈ 2,5 Gio (3 brokers + opérateurs, mesuré) | ≈ 1 Gio pour 1 broker | Plus faible (≈ 0,5 Gio par nœud, documentaire) |
| Complexité | Moyenne : l'opérateur absorbe l'exploitation | Élevée en exploitation | Faible à moyenne |
| Testé dans EXP-01 | ✅ 10 scénarios sur 10 | Connu (projet de groupe) | ❌ Comparaison documentaire |

## Décision

**Kafka 4.4 en mode KRaft, déployé et exploité par l'opérateur Strimzi.**

La raison déterminante est la **relecture de l'historique**. Elle garantit qu'aucune notification n'est perdue, et les recommandations, l'intégration du SI et les enchères en dépendent. Une file RabbitMQ classique supprime les messages consommés. Strimzi rend la sécurité (TLS, SCRAM, ACL) et la haute disponibilité déclaratives, ce qu'une équipe de 3 personnes ne pourrait pas maintenir à la main.

Règles retenues :
- 3 répliques, `min.insync.replicas=2`, producteurs `acks=all` avec idempotence ;
- un `KafkaUser` par service avec le strict nécessaire ; listener unique TLS + SCRAM-SHA-512 ;
- topics déclarés par `KafkaTopic` (auto-création désactivée), nommés `<domaine>.<fait>` ;
- clé du message = identifiant de l'entité (ordre garanti par entité) ;
- publication par *transactional outbox* ; consommateurs idempotents ; `auto.offset.reset=earliest`.

## Conséquences

- ✅ Sécurité et durabilité démontrées dans EXP-01 et reproductibles (YAML versionné).
- ✅ Les nouveaux domaines (enchères, diffusion, analytique) s'abonnent sans modifier les émetteurs.
- ⚠️ Coût mémoire. En production il faut 3 nœuds Kubernetes ; en développement, un cluster à 1 broker suffit (même manifeste, `replicas: 1`).
- ⚠️ Compétence Kafka à développer dans l'équipe : partitions, groupes de consommateurs, idempotence. Ce point est intégré à la [cartographie des compétences](../01-processus/competences-formation.md).
- ⚠️ Mots de passe SCRAM dans des Secrets : chiffrement d'etcd et rotation à prévoir (plan de remédiation).
