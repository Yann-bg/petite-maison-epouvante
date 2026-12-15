# Pipeline CI/CD et politique de tests

> À rédiger. Le schéma **détaillé** du pipeline (fait maison) va dans `docs/images/`.

## Déroulé du pipeline

| # | Étape | Déclencheur | Bloquante | Workflow |
|---|---|---|---|---|
| 0 | Détection des composants présents | PR vers `dev` / `main` | — | `pipeline.yml` |
| 1 | Build et tests unitaires, intégration, acceptation (par service) | PR | oui | `ci-java.yml`, `ci-frontend.yml` |
| 1 | Secrets, dépendances, IaC, SAST | PR + chaque lundi | oui | `securite.yml` |
| 1 | Quality Gate Sonar | PR | oui | `sonar.yml` |
| 1 | Lint des workflows | PR | oui | `pipeline.yml` |
| 2 | Images : build, scan, SBOM, signature, publication GHCR | PR vers `main` | oui | *à venir* |
| 3 | DAST OWASP ZAP sur l'application déployée | PR vers `main` | oui (alertes High) | *à venir* |
| 4 | Déploiement GitOps (Argo CD synchronise `k8s/`) | fusion dans `main` | — | *à venir* |

## Politique de tests

| Type | Objectif | Outil | Où dans le pipeline | Indicateur |
|---|---|---|---|---|
| Unitaires | Règles métier (modération, correspondance des centres d'intérêt) | JUnit 5, AssertJ, Mockito / Vitest | Étape 1 | I1 |
| Tranche web | Contrat HTTP : codes de réponse, 401/403, validation, format des erreurs | `@WebMvcTest`, Spring Security Test | Étape 1 | I1, I2 |
| Intégration | API + PostgreSQL + broker réels et éphémères, vérification réelle des jetons, panne du broker | Testcontainers | Étape 1 | I1, I2 |
| Acceptation | Critères d'acceptation du backlog, exécutés sans modification | Cucumber (Gherkin en français) | Étape 1 | I1 |
| Sécurité statique | Failles dans le code, dépendances, secrets, IaC | CodeQL, Trivy, Gitleaks | Étape 1 | I2 |
| Sécurité dynamique | Failles à l'exécution (en-têtes, injections) | OWASP ZAP baseline | Étape 3 | I2 |
| Bout en bout / smoke | Parcours complet sur l'environnement déployé | Script curl et jq | Après déploiement | I4 |
| Charge | SLO sous charge | k6 (thresholds) | Avant mise en production, et en démonstration | I3 |

## Outils et indicateurs

*À rédiger : comment chaque outil alimente I1 à I4 (tableau de bord Sonar, onglet Security de GitHub, Grafana, historique Actions et Argo CD).*
