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
| 2 | Images des composants modifiés : build sans cache, scan Trivy, SBOM Syft, publication GHCR (tag = 7 premiers caractères du commit), signature Cosign de l'empreinte et SBOM attesté ; pousse la branche de déploiement et affiche le lien de la PR | PR vers `main` (branche du dépôt, hors PR de déploiement) | oui | `images.yml`, `pipeline.yml` |
| 2 bis | Vérification du déploiement : la PR ne change que `k8s/app/pme/images/`, chaque image est désignée par empreinte, signée par `images.yml` et accompagnée de son SBOM attesté | PR de déploiement vers `main` | oui | `pipeline.yml` |
| 3 | DAST OWASP ZAP sur l'application déployée | PR vers `main` | oui (alertes High) | *à venir* |
| 4 | Déploiement GitOps : PR de déploiement (nouveau tag dans `k8s/`) fusionnée dans `main`, puis Argo CD, dans le cluster, tire `k8s/` ; la CI n'a aucun accès au cluster ([ADR 005](../decisions/005-gitops-argocd.md)) | fusion de la PR de déploiement | — | [k8s/argocd/](../../k8s/argocd/) |

## Mise en production en deux pull requests

*En service depuis le 18/12/2026 : images `b1f8c05`, puis `a9af71a`, publiées, déployées par une PR de déploiement et admises par `images-signees` en refus ([rapport](../../k8s/resultats/verification-20261218-143321.txt)).*

| PR | Contenu | Ce que fait la CI |
|---|---|---|
| 1. `dev` → `main` | Le code | Étape 1 complète, puis étape 2 ([`images.yml`](../../.github/workflows/images.yml), un job par composant modifié) : construction sans cache, Trivy, SBOM, publication sur GHCR sous `<composant>:<7 caractères du commit>`, signature. Le job « Branche de déploiement » pousse ensuite `deploiement/<commit>`, partie de `main`, qui ne change que [`k8s/app/pme/images/kustomization.yaml`](../../k8s/app/pme/images/kustomization.yaml) (tag et empreinte `sha256`, écrits par `kustomize edit set image`), et affiche le lien de la PR 2 dans le résumé du run |
| 2. `deploiement/<commit>` → `main` | Les empreintes | Étape 1 (aucun service reconstruit : seul `k8s/` change ; « Manifestes Kubernetes » valide le rendu), puis « Vérification du déploiement » (fichier unique modifié, code des images déjà dans `main`, signatures et SBOM vérifiés). Une fois fusionnée, Argo CD déploie |

Pourquoi ce découpage :

- fusionner du code ne déploie rien ;
- la mise en production est une PR relue, qui passe par Verdict ;
- le retour arrière est un `git revert` de la PR de déploiement.

Points de conception :

- **Lien plutôt que PR automatique.** Une PR créée avec le `GITHUB_TOKEN` ne déclenche aucun workflow : Verdict ne tournerait jamais et la PR resterait bloquée. La PR 2 est donc ouverte par une personne, à partir du lien.
- **Branche de déploiement partie de `main`**, et non du commit de tête de la PR 1 : le fichier des images y contient déjà les empreintes du déploiement précédent. Pas de conflit, et `dev` n'a pas à reprendre `main` après chaque mise en production : `dev` ne modifie jamais ce fichier, donc la fusion de `dev` dans `main` garde la version de `main`. Corrigé le 18/12/2026, après un conflit entre `deploiement/d9b0a54`, partie de `dev`, et `main`.
- **Ordre des deux PR contrôlé.** Le tag d'une image est le commit dont elle est construite : « Vérification du déploiement » exige que ce commit soit dans `main`. Une PR 2 fusionnée avant la PR 1, ou après une PR 1 fusionnée par *Squash* ou *Rebase* (qui réécrivent ses commits), déploierait des images dont le code n'est pas dans `main` : elle est refusée. Vérifié en local : tag présent dans `main` accepté, commit hors de `main` et tag inconnu refusés.
- **Tag = commit de tête de la PR** (`pull_request.head.sha`), et non `GITHUB_SHA`, qui désigne sur une PR un commit de fusion temporaire.
- **Image désignée par son empreinte.** Le manifeste fixe l'empreinte en plus du tag : un tag peut être réécrit, pas une empreinte. Cosign signe l'empreinte, sans clé : Sigstore émet un certificat pour l'identité OIDC de `images.yml`, et c'est cette identité que vérifient la CI et Kyverno. La politique `images-signees` est en refus depuis le 18/12/2026 : un pod dont l'image du projet n'est pas signée par ce workflow n'est pas admis ([k8s/README.md](../../k8s/README.md), contrôle B6).
- **Scan de l'image.** Même règle que pour les dépendances : une vulnérabilité HIGH ou CRITICAL corrigible bloque la publication. Une vulnérabilité sans correctif reste au rapport (archivé 90 jours) et au [plan de remédiation](../03-securite/plan-remediation.md).
- **Composant non publié.** Un composant absent du fichier des images garde l'image de la base, construite en local par `k8s/minikube.sh`.
- **Actions tierces épinglées par commit** (`sigstore/cosign-installer`, `SonarSource/sonarqube-scan-action`), version en commentaire : une étiquette peut être déplacée vers un autre code (règles Sonar S7637 et CodeQL). Les actions `actions/*` et `github/*` sont publiées par GitHub.
- **PR venant d'un fork.** Le jeton y est en lecture seule : la publication n'est tentée que pour une branche du dépôt.

Actions manuelles :

- passer chaque paquet GHCR en **public** après sa première publication (GHCR crée les paquets privés, même pour un dépôt public) ;
- si un paquet existait avant le premier passage de `images.yml` (créé à la main ou par un autre dépôt), lui donner l'accès en écriture pour ce dépôt : *Package settings*, *Manage Actions access*, rôle *Write*. Piste à vérifier si GHCR répond `denied` à la publication, après l'envoi des couches : constaté une fois pour `troc` le 17/12/2026, passé au run suivant le 18/12 sans changement de notre côté, cause non établie ;
- fusionner la PR 1 par **Create a merge commit**, puis seulement ouvrir la PR 2 : dans l'autre ordre, ou après un *Squash* ou un *Rebase*, la PR 2 est refusée (voir « Ordre des deux PR contrôlé »).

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
