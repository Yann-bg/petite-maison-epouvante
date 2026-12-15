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
détection des composants ─► ① CI troc · CI notification · CI frontend · Sécurité · Qualité (Sonar) · Lint pipeline
                                                         │ tout vert
                                                         ▼
                                     ② Images (build, scan Trivy, SBOM, signature) ─► ③ Déploiement GitOps (Argo CD)
```

Les étapes ② et ③ seront ajoutées quand les services existeront. Détail : [docs/01-processus/cicd.md](docs/01-processus/cicd.md).

## Conventions

- Branches : `feat/<n°>-<sujet>` ou `fix/...` → pull request vers `dev` → pull request de `dev` vers `main`.
- Commits : [Conventional Commits](https://www.conventionalcommits.org/fr/) (`feat:`, `fix:`, `docs:`, `ci:`, `test:`...).
- Une pull request n'est fusionnée que si **tous** les contrôles sont verts (règle de protection de branche).
- Aucun secret dans le dépôt : `.env` local (voir `.env.example`), secrets GitHub en CI.

## Démarrage

*À compléter dès que les premiers services existent* (Docker Compose, puis Minikube).

## Feuille de route

| Étape | Contenu | Statut |
|---|---|---|
| 0 | Structure du dépôt, workflows de base | ✅ |
| 1 | Processus : indicateurs, cycle DevSecOps, CI/CD, compétences | ⏳ |
| 2 | Exigences, backlog, architecture technique | ⏳ |
| 3 | Expérimentations : broker (Kafka contre RabbitMQ), TLS/cert-manager, OpenTelemetry | ⏳ |
| 4 | Services troc et notification, frontend, Keycloak | ⏳ |
| 5 | Images, scans, SBOM, signature ; déploiement Minikube et Argo CD | ⏳ |
| 6 | Observabilité, tests de charge k6, DAST OWASP ZAP | ⏳ |
| 7 | Analyse de sécurité et plan de remédiation | ⏳ |
| 8 | Support de soutenance et vidéo de secours | ⏳ |
