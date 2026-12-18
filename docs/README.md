# Documentation et traçabilité des consignes

Ce tableau relie **chaque exigence de la consigne d'évaluation** au livrable qui y répond. Un livrable n'est coché que s'il est rédigé **et** démontrable (test, rapport de pipeline, capture).

## Compétences évaluées

| Compétence | Preuves dans ce dépôt |
|---|---|
| Évaluer la qualité du développement | [Indicateurs](01-processus/indicateurs.md), Quality Gate Sonar, seuils k6 |
| Définir la politique de tests | [CI/CD et tests](01-processus/cicd.md) |
| Définir la politique de sécurité | [Cycle DevSecOps](01-processus/cycle-devsecops.md), [plan de remédiation](03-securite/plan-remediation.md) |
| Superviser une chaîne de livraison continue | [.github/workflows](../.github/workflows/), Argo CD |
| Faciliter la montée en compétences | [Compétences et formation](01-processus/competences-formation.md) |
| Orchestrer la mise en production (disponibilité, montée en charge) | [k8s/](../k8s/) (réplicas, probes, HPA), [tests de charge](../tests/charge/) |
| Expérimenter en bac à sable | [experimentations/](../experimentations/) |
| Démontrer la faisabilité (POC) | Services, démonstration |
| Développer des applications complexes | Microservices, communication par événements, sécurité OIDC |

## Phase 1 : structuration du processus de développement

| Consigne | Livrable | Fait |
|---|---|---|
| 4 indicateurs de conformité (ISO 25010) | [indicateurs.md](01-processus/indicateurs.md) | ☐ |
| Montrer comment ces indicateurs évitent la dette technique | [indicateurs.md § Dette technique](01-processus/indicateurs.md#prévention-de-la-dette-technique) | ☐ |
| Cycle de vie DevSecOps, mesures de sécurité **par étape** | [cycle-devsecops.md](01-processus/cycle-devsecops.md) | ☐ |
| Schéma **détaillé** du CI/CD | [cicd.md](01-processus/cicd.md) | ☐ |
| Tests automatisés : types et outils | [cicd.md § Tests](01-processus/cicd.md#politique-de-tests) | ☐ |
| Comment les outils suivent les indicateurs | [cicd.md § Outils et indicateurs](01-processus/cicd.md#outils-et-indicateurs) | ☐ |
| Cartographie des compétences | [competences-formation.md](01-processus/competences-formation.md) | ☐ |
| Action de formation | [competences-formation.md § Formation](01-processus/competences-formation.md#action-de-formation) | ☐ |

## Phase 2 : POC

| Consigne | Livrable | Fait |
|---|---|---|
| Exigences fonctionnelles reformulées | [exigences.md](02-poc/exigences.md) | ☐ |
| Backlog : user stories et critères d'acceptation | [backlog.md](02-poc/backlog.md) | ☐ |
| Schéma d'architecture technique **intégrant la sécurité** (BDD, protocoles, frameworks) | [architecture.md](02-poc/architecture.md) | ☐ |
| Protocoles d'expérimentation (environnement, étapes, difficultés, limites, résultats) | [experimentations/](../experimentations/) | ☐ |
| Une fonctionnalité métier respectant le backlog | `services/` | ☐ |
| Respect prouvé par des tests d'appel ou d'acceptation | Tests d'acceptation en CI | ☐ |
| Sécurité : HTTPS/TLS, authentification et autorisation, détection de vulnérabilités | [Keycloak](../keycloak/README.md) ([ADR 001](decisions/001-keycloak.md)), [TLS par cert-manager et Traefik](../k8s/README.md#sécurité), Trivy/CodeQL/ZAP | ☐ |
| Au moins une composante de l'observabilité | Métriques Prometheus + traces OpenTelemetry | ☐ |
| Pipeline CI/CD avec **au moins 2 types de tests** qui évaluent les indicateurs | [pipeline.yml](../.github/workflows/pipeline.yml) | ☐ |
| Démonstration de montée en charge (k6, JMeter, Siege) | [tests/charge/](../tests/charge/) | ☐ |

## Phase 3 : plan de remédiation

| Consigne | Livrable | Fait |
|---|---|---|
| Analyse des résultats de tests et des métriques | [analyse-v1.md](03-securite/analyse-v1.md) | ☐ |
| Vulnérabilités identifiées (y compris sous charge) | [analyse-v1.md](03-securite/analyse-v1.md) | ☐ |
| Préconisations justifiées | [plan-remediation.md](03-securite/plan-remediation.md) | ☐ |

## Soutenance (20 min + 15 min d'échange)

| Consigne | Livrable | Fait |
|---|---|---|
| Présentation technique, termes précis | [soutenance/plan.md](soutenance/plan.md) | ☐ |
| Démonstration préparée (limiter l'« effet démo ») | [soutenance/scenario-demo.md](soutenance/scenario-demo.md) | ☐ |
| Vidéo de secours | `soutenance/` (hors dépôt si trop lourde) | ☐ |

## Décisions d'architecture (ADR)

Chaque choix structurant est consigné dans [decisions/](decisions/) : contexte, options comparées, décision, conséquences. Modèle : [000-modele.md](decisions/000-modele.md).
