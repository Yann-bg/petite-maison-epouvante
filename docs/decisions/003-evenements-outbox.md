# ADR 003 : communication par événements, publiés par *transactional outbox*

- **Statut** : acceptée
- **Date** : 2026-12-15
- **Liée à** : [ADR 004](004-kafka-strimzi.md) (choix du broker), [EXP-01](../../experimentations/01-kafka.md)

## Contexte

Quand une annonce est publiée, les membres intéressés par sa catégorie doivent être notifiés (EF-08). Deux exigences pèsent sur la manière de relier le service troc au service notification :

- **ENF-05 :** aucune notification perdue si un service est temporairement indisponible ;
- **ENF-06 :** ajouter un domaine (enchères, recommandations) sans modifier les domaines existants.

Un appel REST direct de troc vers notification couplerait les deux services : si notification est indisponible, troc échoue ou perd la notification, et chaque nouvel abonné obligerait à modifier troc. La communication se fait donc par **événements** : troc publie le fait métier `annonce.publiee`, sans savoir qui s'y abonne.

Il reste un problème classique, celui de la **double écriture**. Publier une annonce, c'est écrire dans PostgreSQL **et** dans Kafka. Ces deux systèmes ne partagent pas de transaction, d'où deux incohérences possibles :

| Ordre | Défaillance | Effet |
|---|---|---|
| Base, puis Kafka | Kafka indisponible, ou le service s'arrête entre les deux | Annonce publiée, **notification perdue** (ENF-05 violée) |
| Kafka, puis base | La transaction échoue après l'envoi (contrainte, panne) | **Notification d'une annonce qui n'existe pas** |

## Options étudiées

| Critère | Double écriture directe | **Transactional outbox + relais** | Outbox + CDC (Debezium) | Transactions Kafka seules |
|---|---|---|---|---|
| Atomicité base + événement | ❌ | ✅ même transaction PostgreSQL | ✅ | ❌ ne couvrent pas PostgreSQL |
| Publication si Kafka est indisponible | ❌ erreur ou perte | ✅ l'événement attend dans la table | ✅ | ❌ |
| Latence de publication | Immédiate | Intervalle du relais (500 ms) | Faible (lecture du WAL) | Immédiate |
| Composants à exploiter | Aucun | Aucun : une table et une tâche planifiée | Kafka Connect, Debezium, réplication logique PostgreSQL | Aucun |
| Plusieurs réplicas du service | — | ✅ `FOR UPDATE SKIP LOCKED` | ✅ | — |
| Testable dans la CI | ✅ | ✅ Testcontainers, panne simulée | Lourd | ✅ |
| Adapté à 3 personnes | — | ✅ | ❌ trop d'infrastructure pour le POC | — |

## Décision

**Transactional outbox avec relais par interrogation périodique (*polling*).**

1. Dans la transaction qui publie l'annonce, le service écrit aussi l'événement dans la table `outbox_evenement`. Les deux sont enregistrés, ou aucun.
2. Le relais (`RelaisOutbox`) lit toutes les 500 ms un lot d'événements en attente (`FOR UPDATE SKIP LOCKED`). Il les publie dans Kafka (`acks=all`, idempotence) et ne les marque publiés **qu'après l'accusé de réception**.
3. Au premier échec, le lot s'arrête. Les événements suivants attendent le prochain passage, ce qui préserve l'ordre.
4. Garantie obtenue : **au moins une fois**. Un événement peut être renvoyé si le service s'arrête entre l'envoi et le marquage. Le consommateur est donc **idempotent** : il ignore un `id-evenement` déjà traité (service notification).
5. Les événements publiés sont conservés 7 jours (audit, rejeu manuel), puis purgés chaque nuit.

CDC avec Debezium est la cible si le volume d'événements ou l'exigence de latence augmente. Le format de la table et des messages n'aurait pas à changer.

## Conséquences

- ✅ **Démontré par les tests d'intégration** (`ResilienceKafkaIT`). Broker gelé : la publication d'une annonce répond `201` sans attendre Kafka, le relais échoue (métrique `troc_outbox_echecs_total`) et l'événement reste en attente (`troc_outbox_en_attente`). Broker revenu : l'événement est livré sans intervention.
- ✅ Une panne de Kafka ne bloque pas la publication des annonces : isolation des pannes.
- ✅ La trace OpenTelemetry n'est pas coupée par l'asynchronisme. Le contexte W3C de la requête est conservé avec l'événement puis restauré à l'envoi (ENF-09).
- ✅ Un nouveau domaine s'abonne au topic sans modifier troc (ENF-06).
- ⚠️ Latence ajoutée d'au plus un intervalle du relais (500 ms), sans effet pour une notification.
- ⚠️ Doublons possibles : l'idempotence du consommateur est **obligatoire**. Elle est testée côté notification (US-06).
- ⚠️ La table outbox grossit si Kafka reste indisponible longtemps. L'alerte Prometheus sur `troc_outbox_en_attente` le signale ; la purge ne supprime que les événements publiés.
- ⚠️ Le relais garde une transaction ouverte pendant l'envoi d'un lot. Les délais du producteur sont donc bornés (`max.block.ms=5000`, `delivery.timeout.ms=10000`). Le test de panne a mis en évidence le comportement par défaut (blocage de 60 s), ce qui a motivé cette correction.
