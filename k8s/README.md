# Déploiement Kubernetes (Minikube, GitOps avec Argo CD)

Ce dossier décrit **tout** le cluster : opérateurs, couche sécurité et application. Argo CD le lit dans le dépôt et l'applique ([ADR 005](../docs/decisions/005-gitops-argocd.md)). La CI n'a aucun accès au cluster.

Chaque affirmation de cette page est rejouée par [`verifier.sh`](verifier.sh). Le numéro entre crochets, par exemple **[C2]**, renvoie au contrôle correspondant. Dernier rapport : [36 PASS, 0 FAIL](resultats/verification-20261218-143321.txt), le 18/12/2026, avec les images publiées et signées par la CI et `images-signees` en refus **[B6]**. Le précédent, [35 PASS, 0 FAIL](resultats/verification-20261217-115326.txt) le 17/12/2026, portait sur un cluster vierge déployé par Argo CD sans intervention. Il était opérationnel en une douzaine de minutes ([ADR 005](../docs/decisions/005-gitops-argocd.md#conséquences)).

## Structure

| Dossier | Contenu | Appliqué par |
|---|---|---|
| [`argocd/`](argocd/) | Application racine, projets, une Application par composant, valeurs des charts Helm | Argo CD (Application `racine`) |
| [`securite/`](securite/) | Namespace (Pod Security `restricted`), autorité de certification, middlewares Traefik, NetworkPolicies, politiques Kyverno et leurs tests | Application `securite`, vague 2 |
| [`app/base/`](app/base/) | Kafka (Strimzi), bases PostgreSQL (CloudNativePG), Keycloak, troc, notification, interface, Ingress | — |
| [`app/pme/`](app/pme/) | Variante Minikube : réplicas réduits pour un seul nœud (Kustomize) | Application `epouvante`, vague 3 |
| [`app/pme/images/`](app/pme/images/kustomization.yaml) | Images publiées par la CI : tag de commit et empreinte. Seul fichier modifié par une PR de déploiement ([cicd.md](../docs/01-processus/cicd.md#mise-en-production-en-deux-pull-requests)) | CI (job « Branche de déploiement ») |
| [`monitoring/`](monitoring/) | Prometheus, Grafana, Tempo (tâche 3) | — |
| [`minikube.sh`](minikube.sh) | Création du cluster et installation d'Argo CD | à la main, une fois |
| [`verifier.sh`](verifier.sh) | Vérification du cluster déployé | à la main |

### Ordre de déploiement

L'Application `racine` (motif *app of apps*) applique le namespace `epouvante`, les deux projets et les Applications. Les **vagues de synchronisation** imposent l'ordre :

| Vague | Applications | Pourquoi cet ordre |
|---|---|---|
| 1 | `traefik`, `cert-manager`, `strimzi`, `cloudnative-pg`, `kyverno` (charts Helm officiels, versions fixées) | Les CRD et les webhooks doivent exister avant les ressources qui les utilisent |
| 2 | `securite` | Les politiques d'admission et les NetworkPolicies sont actives **avant** l'arrivée du premier pod applicatif |
| 3 | `epouvante` | Application |

| Composant | Chart | Version de l'application |
|---|---|---|
| Argo CD | argo-cd 10.20.12 | 3.6.6 |
| Traefik | traefik 43.3.0 | 3.8 |
| cert-manager | cert-manager v1.21.3 | 1.21.3 |
| Strimzi | strimzi-kafka-operator 1.4.0 | Kafka 4.4.0 (KRaft) |
| CloudNativePG | cloudnative-pg 0.30.0 | 1.31, PostgreSQL 18.7 |
| Kyverno | kyverno 3.10.0 | 1.20 |

Deux projets Argo CD bornent ce que chaque Application peut créer. `plateforme` (les charts) peut créer des ressources de niveau cluster. `epouvante` (application et sécurité) ne peut créer que des namespaces, des `ClusterIssuer` et des politiques Kyverno à ce niveau.

## Installation

Prérequis : Docker, minikube, kubectl, helm, openssl. Sous Windows, utiliser Git Bash.

```bash
bash k8s/minikube.sh                      # cluster, images, Argo CD, puis synchronisation de main
REVISION=feat/k8s bash k8s/minikube.sh    # valider une branche poussée avant sa fusion
bash k8s/verifier.sh                      # contrôles A à F, rapport dans k8s/resultats/
```

Le script crée un cluster d'un nœud (profil `pme`, 6 CPU, 8 Go). Il utilise le CNI **Calico**, car le CNI par défaut de Minikube n'applique pas les NetworkPolicies, et l'extension **metrics-server**, qui alimente les HPA.

Tant que la CI ne publie pas les images sur GHCR (tâche 2), le script les construit et les charge dans le cluster sous leur nom définitif.

Seul secret créé à la main : `keycloak-admin`, le compte d'administration du realm `master`. Son mot de passe est tiré au hasard et n'est jamais écrit sur disque. Les opérateurs génèrent tous les autres secrets dans le cluster : comptes PostgreSQL (CloudNativePG), comptes Kafka et autorité du cluster Kafka (Strimzi), certificats (cert-manager). Aucun secret n'est versionné.

Mesuré sur le cluster `pme` : 12 pods dans `epouvante`, dont le Job d'import terminé. Ils consomment 99 m de CPU et 2,7 Gio de mémoire au repos (`kubectl top`). Le nœud entier, opérateurs compris, utilise 6,0 Gio.

## Application

| Composant | Déploiement | Durcissement |
|---|---|---|
| troc, notification | Deployment sans `replicas` fixe : le HPA décide (troc : 2 à 5 réplicas, notification : 2 à 3, car le topic a 3 partitions ; minimum ramené à 1 dans `pme` ; cible 70 % du CPU) ; PodDisruptionBudget ; répartition entre nœuds | Utilisateur 10001, racine en lecture seule, aucune capacité, seccomp `RuntimeDefault` ; sondes de démarrage, de vie et de disponibilité sur le port de gestion 8081 ; arrêt gracieux (pause de 5 s avant SIGTERM, 40 s au plus) |
| Interface (nginx) | HPA de 2 à 4 réplicas, PodDisruptionBudget | Utilisateur 101, racine en lecture seule, sondes sur `/sante` |
| Keycloak 26.8.3 | 1 réplica dans `pme`, 2 dans `base` ; base PostgreSQL dédiée | Mode production (`start --optimized`), racine en lecture seule ; voir [keycloak/](../keycloak/README.md) |
| Kafka 4.4 | 1 nœud mixte (contrôleur et broker) dans `pme`, 3 dans `base` (réplication 3, `min.insync.replicas` 2) | Listener unique TLS + SCRAM-SHA-512, autorisation par ACL |
| PostgreSQL 18.7 | Un cluster CloudNativePG **par service** ([ADR 002](../docs/decisions/002-base-par-service.md)) : 1 instance dans `pme`, 2 dans `base` | TLS imposé par les clients (`sslmode=verify-full` avec l'autorité du cluster) |

Les HPA reçoivent des mesures **[A3]**. Les 19 conteneurs des 11 pods en service tournent sans root, avec une racine en lecture seule et sans capacité **[A1, A2]**. Ce contrôle couvre aussi les pods créés par les opérateurs (Kafka, PostgreSQL).

### Kafka : topics et droits

| Topic | Partitions | Rétention |
|---|---|---|
| `annonce.publiee` | 3 | 7 jours |
| `annonce.publiee.dlt` (rebut, [ADR 006](../docs/decisions/006-consommation-evenements.md)) | 3 | 30 jours |

| `KafkaUser` (SCRAM-SHA-512) | Droits (ACL) |
|---|---|
| `troc` | Écrire et décrire `annonce.publiee` |
| `notification` | Lire et décrire `annonce.publiee` dans le groupe `notification` ; écrire et décrire `annonce.publiee.dlt` |

Le parcours complet passe par ces droits : une annonce publiée par HTTPS déclenche une notification en moins d'une seconde **[D5, D6]**. Le groupe de consommateurs ne prend pas de retard **[D7]**.

Le retard par groupe est exporté par le composant *Extra Metrics* de Strimzi (`kafka_consumergroup_lag`). Il remplace le Kafka Exporter, déclaré obsolète dans Strimzi 1.4. Une partition qui n'a encore reçu aucun message n'a pas d'offset validé, et son retard vaut alors `-1`. Le contrôle D7 lit donc la somme par groupe, `kafka_consumergroup_lag_sum`, qui ne compte que les partitions consommées.

**Écart trouvé grâce aux ACL.** Le premier déploiement a échoué avec `GroupAuthorizationException`. Le consommateur utilisait le groupe `annonces-publiees` et non `notification` : avec Spring Kafka, `@KafkaListener(id = …)` prend l'identifiant comme groupe et ignore `group-id`. Correction : `idIsGroup = false`. Un test d'intégration vérifie désormais le nom du groupe réellement utilisé (`ConsommationKafkaIT`).

## Sécurité

### Point d'entrée : Traefik

| Mesure | Contrôle |
|---|---|
| HTTP redirigé vers HTTPS (301) | **[C1]** |
| TLS 1.3 minimum : une connexion TLS 1.2 est refusée | **[C2]** |
| Certificat ECDSA émis par l'autorité locale (cert-manager) pour `epouvante.local` et `auth.epouvante.local` | **[C3]** |
| HSTS d'un an (`includeSubDomains`), `nosniff` ; CSP à nonce de l'interface conservée | **[C4, C5]** |
| Routes : `/` vers l'interface, `/api/troc` et `/api/notifications` vers les services ; lecture publique des annonces, jeton exigé ailleurs | **[C6, C7]** |
| Keycloak : seuls `/realms` et `/resources` sont routés ; la console d'administration n'est pas exposée (404) | **[C8, C9]** |
| Limitation de débit par adresse sur les API : 50 requêtes par seconde, pointe de 100 | **[C10]** : 400 requêtes, dont 50 en parallèle, donnent 148 réponses 200 et 252 réponses 429 |

Keycloak connaît son adresse publique (`KC_HOSTNAME=https://auth.epouvante.local`) et fait confiance aux en-têtes `X-Forwarded-*` de Traefik. L'émetteur des jetons est donc l'adresse HTTPS publique, même si les services lisent les clés en interne (`http://keycloak:8080`) **[C8, D3]**.

### Admission

| Couche | Règle | Contrôle |
|---|---|---|
| Pod Security Admission | Niveau `restricted` imposé sur `epouvante` : un pod root est refusé | **[B2]** |
| Kyverno `conteneurs-durcis` | Racine en lecture seule, limite mémoire et requête CPU sur tous les conteneurs, y compris d'initialisation | **[B4]** |
| Kyverno `images-autorisees` | Registres autorisés (projet sur GHCR, Strimzi, CloudNativePG, keycloak-config-cli) et version fixée : `latest` ou étiquette absente refusées | **[B3]** |
| Kyverno `sondes-obligatoires` | Tout Deployment déclare une sonde de disponibilité et une sonde de vie | **[B5]** |
| Kyverno `images-signees` | Signature Cosign *keyless* par `.github/workflows/images.yml` du dépôt, en **refus** depuis le 18/12/2026 ; Kyverno injoignable : pod refusé (`failurePolicy: Fail`) | **[B6]** ; pods réels recréés sous la politique : admis |

Les politiques sont testées sans cluster : 19 cas, conformes et fautifs, avec `kyverno test k8s/securite/kyverno/tests`. Chaque règle a été dégradée une à une (11 mutations) : chaque mutation fait échouer au moins un cas.

Le job CI « Manifestes Kubernetes » rejoue ces tests. Il rend aussi les manifestes comme Argo CD et leur applique les politiques : un Deployment non conforme fait échouer la PR avant d'arriver au cluster. Vérifié en local : une racine modifiable et une image `latest` injectées dans le rendu donnent 2 échecs (code de sortie 1).

### Réseau

Toutes les NetworkPolicies sont en **refus par défaut**, entrée et sortie, puis chaque flux nécessaire est ouvert un par un ([`reseau.yaml`](securite/reseau.yaml)) :

| Depuis | Vers | Contrôle |
|---|---|---|
| troc | sa base, Kafka (9093), Keycloak (JWKS) : autorisé | **[E1, E3, E4]** |
| troc | base de notification, Internet : bloqué | **[E2, E5]** |
| interface | bases, Kafka, Keycloak : bloqué | **[E6, E7, E8]** |
| notification | base du troc : bloqué | **[E9]** |

**Piège rencontré.** Une NetworkPolicy sans `metadata.namespace`, appliquée sans `-n`, s'installe dans `default` sans aucune erreur, et ne protège alors rien. Chaque politique déclare désormais son namespace, et les contrôles E vérifient le blocage réel, pas seulement la présence des politiques.

## Keycloak en cluster

- **Image optimisée** ([keycloak/Dockerfile](../keycloak/Dockerfile)) : l'image officielle reconstruit Quarkus au démarrage et échoue sur une racine en lecture seule. L'image du projet est construite une fois (`kc.sh build`, PostgreSQL, santé et métriques), puis démarrée avec `start --optimized`.
- **Import idempotent du realm** : après chaque synchronisation, un Job (crochet `PostSync` d'Argo CD) applique `keycloak/realm/epouvante-realm.json` avec keycloak-config-cli **[D1]**. Une modification faite à la main dans Keycloak est annulée au passage suivant **[F1]** : la durée du jeton, portée à 3 600 s, revient à 300 s. Les tests de [keycloak/](../keycloak/README.md#import-idempotent) prouvent que l'import conserve comptes et clés de signature.
- **Parcours OIDC réel** : connexion *code* + PKCE par HTTPS, jeton pour les audiences `troc` et `notification` **[D3]**, puis appel des deux API **[D4, D5]**.

## Accès depuis le poste

Sous Windows, [`scripts/lancer.ps1`](../scripts/lancer.ps1) enchaîne tout ce qui suit, après avoir installé les outils et lancé [`minikube.sh`](minikube.sh) : tunnel et redirection en arrière-plan, fichier `hosts`, autorité locale (magasin de la machine), comptes de démonstration, puis affichage des adresses et des identifiants. La procédure manuelle reste décrite ci-dessous.

Procédure suivie le 17/12/2026 sous Windows 11. Le tunnel donne l'adresse `127.0.0.1` à Traefik. Le `curl` de Windows, qui s'appuie sur le magasin de certificats du système, obtient 200 sur https://epouvante.local et sur https://auth.epouvante.local avec un certificat jugé valide. L'interface d'Argo CD s'ouvre dans le navigateur.

1. **Tunnel** : `minikube -p pme tunnel`, dans un terminal PowerShell **administrateur** laissé ouvert. Le service Traefik (`LoadBalancer`) reçoit l'adresse `127.0.0.1`.
2. **Noms** : ajouter `127.0.0.1 epouvante.local` et `127.0.0.1 auth.epouvante.local` au fichier `C:\Windows\System32\drivers\etc\hosts`, édité en administrateur.
3. **Autorité locale** : l'exporter (Git Bash), puis l'installer dans « Autorités de certification racines de confiance » de l'utilisateur. Fermer ensuite toutes les fenêtres du navigateur.
   `kubectl -n cert-manager get secret epouvante-ac -o jsonpath='{.data.ca\.crt}' | base64 -d > epouvante-ac.crt`
   Firefox ignore ce magasin par défaut : passer `security.enterprise_roots.enabled` à `true`.
4. **Comptes** : `bash k8s/comptes-demo.sh` crée `alice` et `bruno` (`MEMBRE`) et `modo` (`MODERATEUR`). Leur mot de passe commun est tiré au hasard, rangé dans le Secret `comptes-demo` et jamais versionné. Une connexion *code* + PKCE avec `alice` puis `modo` donne des jetons pour les audiences `troc` et `notification`, avec les rôles `MEMBRE`, puis `MEMBRE` et `MODERATEUR`. `GET /api/notifications` répond 200.
   Lire le mot de passe : `kubectl -n epouvante get secret comptes-demo -o jsonpath='{.data.password}' | base64 -d` (Git Bash). En PowerShell, `base64` n'existe pas : passer par `[Convert]::FromBase64String`, comme indiqué dans l'en-tête du script.
5. **Argo CD** : `kubectl -n argocd port-forward svc/argocd-server 8443:443`, puis https://localhost:8443, compte `admin`. Mot de passe : Secret `argocd-initial-admin-secret`. Le navigateur signale une connexion non sécurisée : Argo CD présente son propre certificat autosigné (voir les limites).

| Adresse | Contenu |
|---|---|
| https://epouvante.local | Interface, avec `/api/troc` et `/api/notifications` derrière |
| https://auth.epouvante.local | Pages de connexion de Keycloak. La console d'administration est fermée **[C9]** |
| https://localhost:8443 | Argo CD, par redirection de port |

Parcours fait à la main dans le navigateur le 17/12/2026 : alice choisit la catégorie Figurines, bruno publie une annonce de cette catégorie, et la notification arrive chez alice (troc, Kafka, notification). Ce premier passage a révélé un défaut que ni les tests unitaires ni `verifier.sh` ne voyaient : la liste des notifications était appelée sans jeton, d'où un 401. Il est corrigé et couvert par un test ([frontend/](../frontend/README.md#tests)). Le test de bout en bout de la tâche 5 automatisera ce parcours dans un vrai navigateur.

## Limites et suites

| Limite | Suite |
|---|---|
| Sur Minikube, Argo CD juge sain un `LoadBalancer` ou un Ingress sans adresse externe ([valeurs d'Argo CD](argocd/valeurs/argocd.yaml)) : sans `minikube tunnel`, l'adresse n'arrive jamais et les vagues suivantes resteraient bloquées | Règle propre à Minikube, à retirer sur un cluster doté d'un vrai répartiteur de charge |
| Un seul nœud : PodDisruptionBudget, répartition entre nœuds et réplication Kafka à 3 ne sont pas éprouvés | Variante `base` sur un cluster de plusieurs nœuds |
| Les 4 composants sont désignés par leur empreinte GHCR (`app/pme/images`) : une image construite en local n'est plus déployée, une modification de code n'atteint le cluster qu'après publication par la CI (PR vers `main`) | Accepté : seules des images scannées et signées tournent. Pour essayer une image locale, retirer son entrée de `app/pme/images` sur une branche, et `images-signees` la refusera : passer par la CI |
| Première vérification de signature après un redémarrage du cluster : plus de 15 s (cache Sigstore vide), puis 0 à 1 s | Délai du webhook porté à 30 s, le maximum ; au-delà, le pod est refusé et son contrôleur réessaie |
| Après un redémarrage de Minikube, `user-operator` de Strimzi peut boucler sur sa sonde de vie (charge du démarrage, constaté le 18/12/2026) | `kubectl -n epouvante delete pod -l strimzi.io/name=evenements-entity-operator` ; reprend en 2 min |
| `scripts/lancer.ps1` lancé de bout en bout le 18/12/2026 sur le poste de développement, outils et cluster déjà présents : l'installation des outils et la création du cluster par le script ne sont pas éprouvées | Lancement sur un PC Windows sans outils, à consigner ici |
| Les empreintes des images ne sont écrites que sur `main` (branche de déploiement partie de `main`) : sur `dev`, `app/pme/images` garde celles de sa dernière fusion avec `main`, et `-Revision dev` peut déployer des images plus anciennes | Accepté : `dev` n'est pas déployée en continu. Pour la déployer à jour, fusionner d'abord `main` dans `dev` |
| Secrets Kubernetes non chiffrés dans etcd | [Plan de remédiation](../docs/03-securite/plan-remediation.md) : chiffrement au repos |
| Comptes Kafka en SCRAM : mot de passe partagé entre le client et le broker | Plan de remédiation : authentification mTLS par certificat client |
| Derrière Traefik, trafic interne en HTTP (Traefik vers les services, services vers Keycloak pour les clés) : seules les NetworkPolicies le protègent | [Plan de remédiation](../docs/03-securite/plan-remediation.md) : mTLS entre pods |
| Supervision (alertes, tableaux de bord) absente | Tâche 3 : `monitoring/` |
