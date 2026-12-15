# EXP-01 : Kafka sur Kubernetes avec l'opérateur Strimzi

**Statut : terminée le 15/12/2026. Kafka et Strimzi sont adoptés ([ADR 004](../docs/decisions/004-kafka-strimzi.md)).**

## Objectif et hypothèse

Le POC repose sur un événement `annonce.publiee` émis par le service troc et consommé par le service notification. L'expérimentation doit montrer qu'un broker Kafka déployé sur Kubernetes satisfait les exigences de la plateforme :

| Exigence | Critère de réussite mesurable |
|---|---|
| ENF-01 sécurité | Trafic chiffré (TLS) ; client non authentifié, mauvais mot de passe ou connexion en clair refusés ; chaque service limité à ses droits (ACL) |
| ENF-05 aucune notification perdue | Les événements publiés pendant l'arrêt du consommateur sont tous reçus à son redémarrage, sans doublon |
| Fiabilité | L'arrêt brutal d'un broker pendant la production ne fait perdre ni dupliquer aucun message |
| ENF-04 pics de charge | Débit très supérieur au besoin du POC (quelques événements par seconde, quelques centaines pendant le festival) |
| Exploitabilité | Cluster, topics, utilisateurs et ACL déclarés en YAML versionné (GitOps), sans manipulation manuelle |

**Hypothèse :** l'opérateur Strimzi permet de déclarer tout cela en manifestes Kubernetes. Il apporte ce que le déploiement manuel du projet de groupe (un broker en StatefulSet, trafic en clair, sans ACL) ne fournissait pas.

## Environnement de test

| Élément | Version / valeur |
|---|---|
| Poste | Windows 11 Pro, 20 cœurs logiques, 16 Go de RAM |
| Conteneurs | Docker Desktop (moteur 29.8.0, WSL 2) |
| Cluster | Minikube v1.39.0, profil dédié `pme` (driver docker, 4 CPU, 6 Go), Kubernetes v1.37.0, containerd 2.3.4 |
| Outils | kubectl 1.36.1, Helm 4.3.3 |
| Opérateur | Strimzi 1.4.0 (chart Helm `oci://quay.io/strimzi-helm/strimzi-kafka-operator`), API `kafka.strimzi.io/v1` |
| Kafka | 4.4.0 en mode KRaft (sans ZooKeeper) |
| Topologie | 3 nœuds `controller` + `broker`, 1 Gio de mémoire et 2 Gio de disque chacun |
| Sécurité | Listener unique TLS sur le port 9093, authentification SCRAM-SHA-512, autorisations `simple` (ACL) |
| Durabilité | Réplication 3, `min.insync.replicas=2`, producteurs `acks=all` (idempotence activée par défaut) |

## Étapes pour reproduire

Fichiers : [experimentations/01-kafka/](01-kafka/).

```bash
# 1. Cluster dédié
minikube start -p pme --driver=docker --memory=6144 --cpus=4

# 2. Opérateur Strimzi, limité au namespace de l'expérimentation
kubectl create namespace exp-kafka
helm install strimzi oci://quay.io/strimzi-helm/strimzi-kafka-operator -n exp-kafka \
  --set watchNamespaces="{exp-kafka}" --wait

# 3. Cluster Kafka, topics, utilisateurs (Secrets générés par Strimzi), pods clients
cd experimentations/01-kafka
kubectl apply -f 1-cluster.yaml && kubectl -n exp-kafka wait kafka/evenements --for=condition=Ready --timeout=600s
kubectl apply -f 2-topics.yaml -f 3-utilisateurs.yaml -f 4-clients.yaml

# 4. Scénarios de test : rapport dans resultats/
./exp01.sh

# 5. Nettoyage
minikube delete -p pme
```

| Manifeste | Contenu |
|---|---|
| `1-cluster.yaml` | `KafkaNodePool` (3 nœuds KRaft) et `Kafka` (listener TLS + SCRAM, ACL, réplication) |
| `2-topics.yaml` | `annonce.publiee` (3 partitions, 3 répliques, rétention 7 jours) et `exp.charge` (mesures) |
| `3-utilisateurs.yaml` | Un `KafkaUser` par service : `troc` (écriture seule), `notification` (lecture seule + groupe), `intrus` (aucun droit utile), `banc` (mesures) |
| `4-clients.yaml` | Un pod client par identité, avec la CA du cluster et **son seul** mot de passe ; UID et GID 10001, capabilities retirées, système de fichiers en lecture seule, limites CPU et mémoire |

## Résultats

Rapport brut de la dernière exécution : [resultats/rapport-20261215-145025.txt](01-kafka/resultats/rapport-20261215-145025.txt). **10 scénarios sur 10 conformes, à chacune des 3 exécutions complètes.** Les mesures sont données en fourchette sur ces 3 exécutions.

| # | Scénario | Résultat attendu | Résultat obtenu |
|---|---|---|---|
| T1 | Déploiement déclaratif | Cluster prêt sans intervention manuelle | ✅ Prêt en **73 s** ; topics et utilisateurs créés par l'opérateur |
| T2a | `troc` publie sur `annonce.publiee` | Accepté | ✅ |
| T2b | `notification` consomme | Message reçu | ✅ |
| T3a | `troc` tente de lire | Refus | ✅ `GroupAuthorizationException` |
| T3b | `notification` tente de publier | Refus | ✅ `ClusterAuthorizationException` (voir analyse) |
| T3c | Compte authentifié sans droit sur le topic | Refus | ✅ `TopicAuthorizationException` |
| T3d | Mauvais mot de passe | Refus | ✅ `Authentication failed … invalid credentials with SASL mechanism SCRAM-SHA-512` |
| T3e | TLS sans authentification | Aucune donnée | ✅ Aucune métadonnée obtenue |
| T3f | Connexion en clair sur le port TLS | Aucune donnée | ✅ Aucune métadonnée obtenue |
| T4 | 5 événements publiés consommateur arrêté, puis redémarrage | 5 reçus, sans doublon | ✅ **5 / 5** |
| T5 | Arrêt brutal (`--force`) d'un broker pendant l'envoi de 30 000 messages à 1 000 msg/s | 30 000 écrits, aucune erreur | ✅ **30 000 / 30 000** à chaque exécution, 0 erreur, 3 à 6 envois relancés automatiquement vers le nouveau leader ; broker reconstruit en **22 s** |
| T6 | Débit maximal, 200 000 messages de 512 octets, `acks=all`, TLS + SCRAM | Très supérieur au besoin | ✅ Producteur **22 000 à 25 000 msg/s** (10,9 à 12,2 Mo/s) ; consommateur **41 000 à 46 000 msg/s** (20 à 22 Mo/s) |

**Latence pendant la panne (T5, à 1 000 msg/s) :** p50 5 à 6 ms, p95 11 à 46 ms, p99 121 à 496 ms, maximum 557 à 1 091 ms. Les pics correspondent à l'élection d'un nouveau leader pour les partitions du broker arrêté.

**Ressources consommées :** 3,8 Gio pour tout le cluster Minikube. Chaque broker occupe 630 à 830 Mo, l'opérateur Strimzi 260 Mo, l'entity operator 220 Mo.

## Analyse

- **Sécurité (ENF-01) validée.** Aucun accès sans TLS ni sans identité. Chaque service n'a que les droits dont il a besoin : le service troc ne peut pas lire les événements, le service notification ne peut pas en publier. Sans `Write`, un producteur idempotent (comportement par défaut) ne peut pas obtenir d'identifiant de producteur, d'où un refus au niveau du cluster (`ClusterAuthorizationException`) avant même le topic. Le refus reste correct, mais le message d'erreur est moins explicite.
- **Durabilité (ENF-05) validée.** Kafka conserve la position du groupe `notification`. Les événements publiés pendant l'arrêt sont lus au redémarrage, ce qui confirme le scénario d'acceptation « aucune notification perdue » (US-06).
- **Tolérance aux pannes validée.** Avec `acks=all` et `min.insync.replicas=2`, la perte d'un broker sur trois est transparente pour le producteur. Les seuls effets visibles sont quelques relances et une latence ponctuelle d'environ une seconde au plus.
- **Débit :** environ 24 000 msg/s sur un seul poste, soit plusieurs ordres de grandeur au-dessus du besoin. La latence de T6 (environ 2 s) est celle d'un producteur saturé volontairement, file d'envoi pleine. Elle ne représente pas le fonctionnement normal, mesuré en T5 (p95 de 11 à 46 ms).

## Difficultés rencontrées

| Difficulté | Cause | Solution |
|---|---|---|
| Manifestes des tutoriels refusés | Strimzi 1.x ne sert plus que l'API `kafka.strimzi.io/v1` (`v1beta2` retirée) | Schéma vérifié avec `kubectl explain … --api-version=kafka.strimzi.io/v1` |
| Événements « perdus » au premier essai | Un groupe neuf démarre par défaut à la fin du topic (`auto.offset.reset=latest`) et ignore ce qui a été publié avant son premier démarrage | **Décision pour le service notification : `auto.offset.reset=earliest`** et consommateur idempotent (un événement relu n'est traité qu'une fois) |
| Messages JSON altérés par le script de test | Guillemets supprimés par `sh -c` dans `kubectl exec` | Messages envoyés sur l'entrée standard (`kubectl exec -i`) |
| Options des outils Kafka obsolètes | Kafka 4.x a renommé `--producer.config`, `--property`… en `--command-config`, `--reader-property`, `--formatter-property` | Options vérifiées avec `--help` |
| Avertissement réseau au démarrage de Minikube | Accès passager impossible à registry.k8s.io | Accès aux registres vérifié depuis le nœud (`curl`) ; sans impact |
| Chemins altérés sous Git Bash | Git Bash convertit `/opt/...` en chemin Windows | `MSYS_NO_PATHCONV=1` |
| Pods clients refusés par le scan IaC du pipeline (Trivy KSV-0014, HIGH) | Système de fichiers racine inscriptible | `readOnlyRootFilesystem: true`, `/tmp` en `emptyDir`, `LOG_DIR=/tmp/logs` ; tests rejoués : 10/10 |

## Limites identifiées

- **Un seul nœud Kubernetes.** Les 3 brokers partagent la même machine : la panne d'un broker est simulée, pas celle d'un serveur. En production : 3 nœuds dans des zones distinctes, et l'option `rack` de Strimzi pour répartir les répliques.
- **Empreinte mémoire importante pour une petite équipe** : environ 2,5 Gio pour Kafka et ses opérateurs. Elle reste acceptable au regard des fonctions apportées et des évolutions prévues (enchères, intégration du SI, analytique).
- **Garantie « au moins une fois » entre Kafka et les bases de données.** Kafka ne garantit pas seul l'atomicité « écrire en base + publier ». Elle repose sur le *transactional outbox* côté troc et sur l'idempotence côté notification, à valider dans les tests d'intégration du POC.
- **Pas de comparaison expérimentale avec RabbitMQ** : la comparaison est documentaire (voir l'ADR 004).
- **Mots de passe SCRAM.** Ils sont générés et stockés dans des Secrets Kubernetes : à chiffrer au repos (etcd) et à faire tourner en production. Une authentification mTLS par certificat client est une alternative à étudier.

## Conclusion

**Kafka 4.4 avec l'opérateur Strimzi est adopté** pour la communication par événements de la plateforme. Les critères de sécurité, de durabilité, de tolérance aux pannes et de débit sont tous atteints. L'ensemble est décrit en YAML et s'intègre directement à la démarche GitOps (Argo CD).

Ce que l'expérimentation impose au code des services :
- service troc : `acks=all`, idempotence, publication par *transactional outbox* ;
- service notification : groupe `notification`, `auto.offset.reset=earliest`, consommateur idempotent ;
- topics et utilisateurs déclarés par `KafkaTopic` et `KafkaUser`, auto-création désactivée.

Décision formalisée dans l'[ADR 004](../docs/decisions/004-kafka-strimzi.md).
