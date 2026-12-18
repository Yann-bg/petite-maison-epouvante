#!/usr/bin/env bash
# =============================================================================
# Crée le cluster Minikube du projet (profil pme), installe Argo CD, puis lui confie tout le reste.
#
#   bash k8s/minikube.sh                      # déploie la branche main (GitOps)
#   REVISION=feat/k8s bash k8s/minikube.sh    # déploie une autre branche poussée, pour la valider
#
# Prérequis : Docker, minikube, kubectl, helm, openssl. Sous Windows : Git Bash.
# Le script est rejouable : chaque étape vérifie ce qui existe déjà.
# =============================================================================
set -euo pipefail
export MSYS_NO_PATHCONV=1

PROFIL=pme
REVISION=${REVISION:-main}
REGISTRE=ghcr.io/yann-bg/petite-maison-epouvante
RACINE="$(cd "$(dirname "$0")/.." && pwd)"
# Git Bash : chemin au format C:/... pour docker, helm et kubectl, programmes Windows (MSYS_NO_PATHCONV=1)
command -v cygpath >/dev/null 2>&1 && RACINE="$(cygpath -m "$RACINE")"

etape() { printf '\n== %s\n' "$*"; }

etape "1. Cluster Minikube « $PROFIL »"
# Calico : le CNI par défaut de Minikube n'applique pas les NetworkPolicies.
# metrics-server : mesure du CPU des pods, nécessaire aux HPA.
if ! minikube status -p "$PROFIL" >/dev/null 2>&1; then
  minikube start -p "$PROFIL" --driver=docker --memory=8192 --cpus=6 --cni=calico --addons=metrics-server
fi
kubectl config use-context "$PROFIL"

etape "2. Images du projet"
# Une image publiée par la CI (listée dans k8s/app/pme/images/) est tirée de GHCR par le cluster.
# Les autres sont construites ici puis chargées dans le cluster sous le nom de la base
# (imagePullPolicy: IfNotPresent). Le fichier lu est celui de la copie locale : la garder à jour
# avec la révision déployée ($REVISION).
construire() { # construire <nom> <version> <dossier>
  if grep -q "name: $REGISTRE/$1\$" "$RACINE/k8s/app/pme/images/kustomization.yaml"; then
    echo "$1 : image publiée sur GHCR, pas de construction locale"
    return
  fi
  docker build -q -t "$REGISTRE/$1:$2" "$RACINE/$3" >/dev/null
  minikube -p "$PROFIL" image load "$REGISTRE/$1:$2"
}
construire troc 0.1.0 services/troc
construire notification 0.1.0 services/notification
construire frontend 0.1.0 frontend
construire keycloak 26.8.3 keycloak

etape "3. Argo CD"
helm upgrade --install argocd argo-cd --repo https://argoproj.github.io/argo-helm --version 10.20.12 \
  --namespace argocd --create-namespace --values "$RACINE/k8s/argocd/valeurs/argocd.yaml" --wait

etape "4. Secrets hors dépôt"
# Administrateur de Keycloak (realm master) : mot de passe tiré au hasard, jamais écrit sur disque.
# Les autres secrets sont générés dans le cluster par les opérateurs (CloudNativePG, Strimzi, cert-manager).
kubectl apply -f "$RACINE/k8s/securite/namespace.yaml"
if ! kubectl -n epouvante get secret keycloak-admin >/dev/null 2>&1; then
  kubectl -n epouvante create secret generic keycloak-admin \
    --from-literal=username=admin-epouvante --from-literal=password="$(openssl rand -base64 30)"
fi

etape "5. Application racine (révision : $REVISION)"
sed -e "s#targetRevision: main#targetRevision: $REVISION#" -e "s#value: main }#value: $REVISION }#" \
  "$RACINE/k8s/argocd/racine.yaml" | kubectl apply -f -

cat <<FIN

Argo CD synchronise maintenant le cluster sur $REVISION (une dizaine de minutes au premier passage) :
  kubectl -n argocd get applications
Interface d'Argo CD : kubectl -n argocd port-forward svc/argocd-server 8443:443, puis https://localhost:8443
  compte admin, mot de passe : kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' | base64 -d
Accès au site : minikube -p $PROFIL tunnel (terminal dédié), puis k8s/README.md § Accès depuis le poste.
FIN
