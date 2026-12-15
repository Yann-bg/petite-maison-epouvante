# Déploiement Kubernetes (Minikube)

| Dossier | Contenu |
|---|---|
| `app/` | Manifestes de l'application (Kustomize) : Deployments avec probes, ressources, réplicas, HPA |
| `securite/` | cert-manager, Ingress TLS, NetworkPolicies par défaut en refus, politiques Kyverno |
| `monitoring/` | kube-prometheus-stack, Tempo, collecteur OpenTelemetry, tableaux de bord |
| `argocd/` | Applications Argo CD (GitOps) |
