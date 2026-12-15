# Cycle de vie DevSecOps

> À rédiger. Schéma attendu : la boucle « ∞ » DevOps avec, **pour chaque étape**, les mesures de sécurité. Le schéma doit être fait maison (exporté dans `docs/images/`).

| Étape | Activités | Mesures de sécurité | Outils | Indicateur alimenté |
|---|---|---|---|---|
| Planifier | Backlog, user stories, critères d'acceptation | Threat modeling (STRIDE) des nouvelles fonctionnalités, exigences de sécurité dans les critères d'acceptation | GitHub Projects | — |
| Coder | Développement, revue de code | Règles de codage sécurisé (OWASP), hook pre-commit anti-secrets, revue obligatoire | IDE, SonarLint, Gitleaks | I1, I2 |
| Construire | Compilation, tests | SAST, analyse des dépendances (SCA), secrets | CodeQL, Trivy, Gitleaks, Sonar | I1, I2 |
| Tester | Unitaires, intégration, acceptation | Tests des refus 401/403, tests anti-fuite de coordonnées | JUnit, Testcontainers, Cucumber | I1 |
| Livrer | Images de conteneur | Scan d'image, SBOM, signature, image non root et minimale | Trivy, Syft, Cosign | I2 |
| Déployer | GitOps vers Minikube | Politiques d'admission, NetworkPolicies, secrets hors dépôt, TLS | Argo CD, Kyverno, cert-manager | I2, I4 |
| Exploiter | Exécution | DAST, rate limiting, en-têtes de sécurité | OWASP ZAP, Traefik | I2, I3 |
| Superviser | Métriques, traces, logs | Alertes sur les erreurs 401/403/5xx, détection d'anomalies | Prometheus, Grafana, OpenTelemetry | I3, I4 |
| Améliorer | Rétrospective, post-mortem | Mise à jour du registre des risques, plan de remédiation | — | tous |
