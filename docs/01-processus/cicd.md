# Pipeline CI/CD et politique de tests

> À rédiger. Le schéma **détaillé** du pipeline (fait maison) va dans `docs/images/`.

## Déroulé du pipeline

| # | Étape | Déclencheur | Bloquante | Workflow |
|---|---|---|---|---|
| 0 | Détection des composants à construire | PR vers `dev` / `main`, fusion (push), chaque nuit | — | `pipeline.yml` |
| 1 | Build et tests unitaires, intégration, acceptation : **un job par service** | PR (service modifié), fusion, nuit | oui | `ci-java.yml`, `ci-frontend.yml` |
| 1 | Tests du realm Keycloak sur un Keycloak réel (« CI keycloak ») | PR (`keycloak/` modifié), fusion, nuit | oui | `ci-java.yml` |
| 1 | Secrets, dépendances, IaC, SAST | PR, fusion, nuit, chaque lundi | oui | `securite.yml` |
| 1 | Lint des workflows | PR | oui | `pipeline.yml` |
| 1 | Manifestes Kubernetes : rendu Kustomize, tests des politiques Kyverno, politiques appliquées aux manifestes de l'application | PR, fusion, nuit | oui | `pipeline.yml` |
| 1 bis | Quality Gate Sonar (reprend la couverture des jobs de service) | après l'étape 1 | oui | `sonar.yml` |
| 2 | Images : build, scan, SBOM, signature, publication GHCR | PR vers `main` | oui | *à venir* |
| 3 | DAST OWASP ZAP sur l'application déployée | PR vers `main` | oui (alertes High) | *à venir* |
| 4 | Déploiement GitOps : Argo CD, dans le cluster, tire `k8s/` depuis `main` ; la CI n'a aucun accès au cluster ([ADR 005](../decisions/005-gitops-argocd.md)) | fusion dans `main` | — | [k8s/argocd/](../../k8s/argocd/) |

## Une CI par service (microservices)

Chaque service a son propre job de CI (« CI troc », « CI notification »), construit sur le même modèle réutilisable (`ci-java.yml`, paramétré par le nom du service). Résultat, rapports et durée sont donc distincts par service.

**Sur une pull request, seuls les services modifiés sont construits.** Les services ne partagent aucun code : modifier le troc ne peut pas casser le code du service notification. Leurs seuls points communs relancent tous les services :

| Changement | Services construits | Raison |
|---|---|---|
| `services/<s>/…` | `<s>` seulement | Indépendance de construction et de livraison |
| `keycloak/…` | « CI keycloak » seulement | Le realm a ses propres tests ([keycloak/](../../keycloak/README.md)) ; les services vérifient déjà les jetons qu'ils reçoivent |
| `contrats/…` | tous | Le contrat d'événement est vérifié par le producteur **et** le consommateur ([contrats/](../../contrats/README.md)) |
| `.github/…` | tous | La CI elle-même a changé |
| Documentation seule | aucun (Sonar, sécurité et Verdict tournent quand même) | Rien à compiler ni à tester |

Le job « Détection des composants » écrit sa décision et sa raison dans le résumé du run GitHub Actions.

**Filets de sécurité du filtrage.**
- **Contrat testé des deux côtés** : le troc compare le message qu'il écrit réellement dans Kafka à `contrats/annonce.publiee/v1.json`, et le service notification lit ce même exemple. Une divergence casse le build du côté fautif.
- **Reconstruction complète après chaque fusion** dans `dev` ou `main` : deux PR vertes séparément peuvent casser une fois réunies.
- **Reconstruction complète chaque nuit**, sur la branche par défaut : de nouvelles CVE sont publiées sans que le code change, et Trivy les détecte.

**Dépendances Maven.** La CI télécharge Maven et les dépendances depuis le miroir officiel de Maven Central chez Google, et se replie sur Maven Central s'il est injoignable. Maven Central limite le débit des adresses IP partagées des runners GitHub (HTTP 429), ce qui a fait échouer une PR dont le nouveau `pom.xml` invalidait le cache. Les sommes de contrôle sont vérifiées strictement (`--strict-checksums`) : un artefact altéré fait échouer le build (action `.github/actions/preparer-java`).

**Sonar ne relance pas les tests.** Chaque job de service transmet sa couverture JaCoCo et ses classes compilées (artefact `sonar-<service>`, conservé 1 jour). Sonar les reprend et se contente de compiler les services non modifiés. Avant ce changement, toute la suite de tests tournait deux fois par PR. Chaque artefact contient un fichier `composant-sonar.txt` qui nomme son service. `download-artifact` range normalement chaque artefact dans un sous-dossier à son nom, mais pas quand un seul artefact correspond : il le décompresse alors à la racine. La PR #7, première à ne modifier qu'un service, a ainsi vu sa couverture ignorée (0 % mesuré, Quality Gate en échec). Le job Sonar repère désormais les artefacts par ce fichier, et échoue explicitement si des artefacts étaient attendus mais qu'aucun n'est trouvé. Le module `keycloak/` n'a pas de code livré, donc pas de couverture : Sonar compile seulement ses tests pour les analyser.

## Politique de tests

| Type | Objectif | Outil | Où dans le pipeline | Indicateur |
|---|---|---|---|---|
| Unitaires | Règles métier (modération, correspondance des centres d'intérêt) | JUnit 5, AssertJ, Mockito / Vitest | Étape 1 | I1 |
| Tranche web | Contrat HTTP : codes de réponse, 401/403, validation, format des erreurs | `@WebMvcTest`, Spring Security Test | Étape 1 | I1, I2 |
| Intégration | API + PostgreSQL + broker réels et éphémères, vérification réelle des jetons, panne du broker | Testcontainers | Étape 1 | I1, I2 |
| Configuration de sécurité | Realm Keycloak importé dans un Keycloak réel : jeton, flux refusés, mots de passe, force brute | Testcontainers, Spring Security (même validation que les services) | Étape 1 | I2 |
| Acceptation | Critères d'acceptation du backlog, exécutés sans modification | Cucumber (Gherkin en français) | Étape 1 | I1 |
| Composants d'interface | Pages Angular avec le vrai routeur et un faux serveur HTTP : requêtes émises, états de chargement, d'erreur et de vide, garde du rôle, jeton joint aux seules API | Vitest, `HttpTestingController`, `RouterTestingHarness` | Étape 1 | I1, I2 |
| Accessibilité (ENF-07) | Audit WCAG 2.1 A/AA de chaque page (y compris avec erreurs affichées), contraste calculé de chaque paire de couleurs du thème, focus et titres de page | axe-core dans Vitest, calcul WCAG du contraste | Étape 1 | I1 |
| Sécurité statique | Failles dans le code, dépendances, secrets, IaC | CodeQL, Trivy, Gitleaks | Étape 1 | I2 |
| Politiques d'admission | Chaque règle Kyverno refuse une ressource fautive et accepte une ressource conforme (19 cas, 11 mutations toutes détectées) ; les manifestes de l'application respectent les règles | Kyverno CLI | Étape 1 | I2 |
| Sécurité dynamique | Failles à l'exécution (en-têtes, injections) | OWASP ZAP baseline | Étape 3 | I2 |
| Bout en bout / smoke | Parcours complet sur l'environnement déployé : TLS, admission, connexion OIDC, annonce, notification, NetworkPolicies (35 contrôles) | [k8s/verifier.sh](../../k8s/verifier.sh) (curl, openssl, kubectl) | Après déploiement | I4 |
| Charge | SLO sous charge | k6 (thresholds) | Avant mise en production, et en démonstration | I3 |

## Outils et indicateurs

*À rédiger : comment chaque outil alimente I1 à I4 (tableau de bord Sonar, onglet Security de GitHub, Grafana, historique Actions et Argo CD).*
