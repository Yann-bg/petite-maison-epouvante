# La Petite Maison de l'Épouvante : plateforme en ligne (v1, POC)

> *Le lieu de rêve pour frissonner.*

Prototype (v1) de la plateforme numérique de **La Petite Maison de l'Épouvante** : vente en ligne, abonnement au fanzine et **espace communautaire de troc**.
Ce dépôt est le livrable du bloc *Superviser et assurer le développement des applications logicielles* (évaluation individuelle, rôle de Lead Developer).

## Fonctionnalité métier implémentée

**Troc communautaire avec notification par centre d'intérêt.**

1. Un membre authentifié publie un goodie à **échanger** ou à **donner**.
2. L'annonce passe une **modération automatique** (pas de coordonnées personnelles, contenu interdit) ; en cas de doute, un modérateur la valide.
3. Une fois publiée, l'annonce déclenche un **événement**. Le service de notification l'utilise pour prévenir les membres dont les **centres d'intérêt** correspondent.

Backlog détaillé (user stories et critères d'acceptation) : [docs/02-poc/backlog.md](docs/02-poc/backlog.md).

## Architecture (vue rapide)

```
Navigateur ──HTTPS──► Ingress (TLS, cert-manager) ──► frontend (Angular)
                                    │
                                    ├──► service troc ─────┐ événement « annonce publiée »
                                    │      │ PostgreSQL     ▼
                                    │      │          broker de messages
                                    │      │                │
                                    └──► service notification ◄┘   PostgreSQL
                    Keycloak (OIDC, JWT, rôles MEMBRE / MODERATEUR)
     Observabilité : métriques (Prometheus/Grafana) + traces distribuées (OpenTelemetry)
```

Schéma détaillé et justifications : [docs/02-poc/architecture.md](docs/02-poc/architecture.md).

## Arborescence

| Dossier | Contenu |
|---|---|
| [docs/](docs/) | Livrables écrits : processus qualité, POC, sécurité, décisions (ADR), préparation de la soutenance |
| [experimentations/](experimentations/) | Protocoles d'expérimentation en bac à sable (environnement, étapes, difficultés, limites, résultats) |
| [services/troc/](services/troc/) | Service Spring Boot : annonces de troc et modération |
| [services/notification/](services/notification/) | Service Spring Boot : centres d'intérêt et notifications |
| [frontend/](frontend/) | Application Angular (accessibilité RGAA, i18n) |
| [keycloak/](keycloak/) | Realm `epouvante` (clients, rôles, comptes de test) |
| [docker/](docker/) | Environnement de développement local (Docker Compose) |
| [k8s/](k8s/) | Déploiement Minikube : application, sécurité (TLS, NetworkPolicies), monitoring, Argo CD |
| [tests/charge/](tests/charge/) | Tests de charge k6 (démonstration de montée en charge) |
| [scripts/](scripts/) | Démarrage, smoke tests, démonstration |
| [.github/workflows/](.github/workflows/) | Pipeline CI/CD DevSecOps (GitHub Actions) |

## Pipeline CI/CD

Un seul point d'entrée, **Pipeline** ([pipeline.yml](.github/workflows/pipeline.yml)), est déclenché par chaque pull request vers `dev` ou `main` :

```
détection des composants ─► ① CI troc · CI notification · CI keycloak · CI frontend · Sécurité · Qualité (Sonar)
                              · Lint pipeline · Manifestes Kubernetes
                                                         │ tout vert (Verdict)
                                                         ▼
          ② Images, PR vers main seulement (build, scan Trivy, SBOM, signature, publication GHCR) ─► lien vers la PR de déploiement
                                                         ▼
          ③ PR de déploiement vers main (nouveau tag dans k8s/) ─► fusion ─► Argo CD synchronise le cluster
```

L'étape ① est en place. Les étapes ② et ③ sont décrites dans [docs/01-processus/cicd.md](docs/01-processus/cicd.md) ; l'étape ② reste à réaliser.

## Conventions

- Branches : `feat/<n°>-<sujet>` ou `fix/...` → pull request vers `dev` → pull request de `dev` vers `main`.
- Commits : [Conventional Commits](https://www.conventionalcommits.org/fr/) (`feat:`, `fix:`, `docs:`, `ci:`, `test:`...).
- Une pull request n'est fusionnée que si **tous** les contrôles sont verts (règle de protection de branche).
- Aucun secret dans le dépôt : `.env` local (voir `.env.example`), secrets GitHub en CI.

## Démarrage

Sur un PC Windows, depuis la racine du dépôt cloné, une seule commande installe ce qui manque (Git, Python, Docker Desktop, kubectl, Helm, Minikube), déploie la plateforme et affiche les adresses avec les identifiants :

```powershell
powershell -ExecutionPolicy Bypass -File scripts\lancer.ps1
```

Le script demande les droits administrateur (fichier `hosts`, tunnel, autorité de confiance). Premier lancement : téléchargement des outils, puis une dizaine de minutes de déploiement par Argo CD ; redémarrage du PC si Docker Desktop vient d'être installé. Arrêt : même commande avec `-Arreter`. Détail : [k8s/](k8s/README.md#accès-depuis-le-poste).

| Besoin | Commande | Détail |
|---|---|---|
| Tout lancer sur un PC Windows (outils compris) | `powershell -ExecutionPolicy Bypass -File scripts\lancer.ps1` | ci-dessus |
| Un service seul, avec ses tests | `cd services/troc && ./mvnw verify` | PostgreSQL et Kafka éphémères (Testcontainers) |
| Keycloak sur le poste | `cp docker/.env.example docker/.env`, puis `docker compose -f docker/compose.yaml up -d --wait` | [keycloak/](keycloak/README.md#lancement-local) |
| Plateforme complète (Minikube, Argo CD) | `bash k8s/minikube.sh`, puis `bash k8s/verifier.sh` | [k8s/](k8s/README.md) |
| Se connecter à la plateforme dans le navigateur | `minikube -p pme tunnel`, fichier `hosts`, autorité locale, puis `bash k8s/comptes-demo.sh` | [k8s/](k8s/README.md#accès-depuis-le-poste) |

En lancement local, chaque service démarre par `spring-boot:test-run` sa propre base et son propre Kafka : les événements du troc n'atteignent donc pas le service notification. Seule la plateforme complète montre l'échange par Kafka. Suite prévue : un compose de développement avec un Kafka et un PostgreSQL communs.

## Feuille de route

| Étape | Contenu | Statut |
|---|---|---|
| 0 | Structure du dépôt, workflows de base | ✅ |
| 1 | Processus : indicateurs, cycle DevSecOps, CI/CD, compétences | ⏳ |
| 2 | Exigences, backlog, architecture technique | ⏳ |
| 3 | Expérimentations : broker (Kafka contre RabbitMQ), TLS/cert-manager, OpenTelemetry | ⏳ |
| 4 | Services troc et notification, frontend, Keycloak | ⏳ |
| 5a | Déploiement Minikube : manifestes, sécurité, Argo CD ([k8s/](k8s/README.md), 35 contrôles sur le cluster) | ✅ cluster vierge déployé par Argo CD sans intervention, en une douzaine de minutes ; 35/35 (17/12) |
| 5c | Accès depuis le poste : tunnel, autorité locale, comptes de démonstration ([k8s/](k8s/README.md#accès-depuis-le-poste)) ; compose de développement avec un Kafka et un PostgreSQL communs | ⏳ accès et parcours annonce → notification vérifiés dans le navigateur (17/12) ; compose à faire |
| 5b | Images en CI : tag = 7 premiers caractères du commit, scan, SBOM, signature, GHCR ; mise en production en 2 PR vers `main` ([cicd.md](docs/01-processus/cicd.md#mise-en-production-en-deux-pull-requests)) | ✅ 18/12 : les 4 images (commit `a9af71a`) construites, scannées, publiées sur GHCR, signées sans clé, SBOM attesté ; PR de déploiement vérifiée et fusionnée ; Argo CD déploie depuis `main` les images désignées par leur empreinte ; `images-signees` en refus : image signée admise, image non signée refusée (B6), pods réels recréés sous la politique |
| 6 | Observabilité, tests de charge k6, DAST OWASP ZAP | ⏳ |
| 7 | Analyse de sécurité et plan de remédiation | ⏳ |
| 8 | Support de soutenance et vidéo de secours | ⏳ |
