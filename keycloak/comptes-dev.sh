#!/usr/bin/env bash
# =============================================================================
# Comptes de démonstration du realm epouvante, pour le poste de développement.
#
#   alice  MEMBRE        intéressée par les figurines dans les scénarios du backlog
#   bruno  MEMBRE
#   modo   MODERATEUR    (donc aussi MEMBRE : rôle composite)
#
# Les comptes ne sont PAS dans le fichier du realm : ce fichier est aussi importé en cluster, et un mot de
# passe versionné serait public. Le mot de passe vient de docker/.env (COMPTES_DEV_MOT_DE_PASSE).
# Relançable : un compte existant est conservé tel quel (la politique refuse de remettre un mot de passe récent).
# =============================================================================
set -euo pipefail
# Git Bash (Windows) : ne pas convertir les chemins /opt/... destinés au conteneur
export MSYS_NO_PATHCONV=1

# pwd -W : chemin Windows sous Git Bash (lu par docker.exe) ; pwd ailleurs
racine="$(cd "$(dirname "$0")/.." && (pwd -W 2>/dev/null || pwd))"
fichier_env="$racine/docker/.env"
[ -f "$fichier_env" ] || { echo "docker/.env absent : copiez docker/.env.example et remplissez-le." >&2; exit 1; }
set -a
# shellcheck disable=SC1090
. "$fichier_env"
set +a
: "${KEYCLOAK_ADMIN:?}" "${KEYCLOAK_ADMIN_PASSWORD:?}" "${COMPTES_DEV_MOT_DE_PASSE:?}"

compose=(docker compose -f "$racine/docker/compose.yaml")
# kcadm s'exécute dans le conteneur ; les mots de passe y passent par l'environnement :
# ils ne figurent ni dans ce script ni dans l'historique du shell.
kcadm() {
  "${compose[@]}" exec -T -e ADMIN="$KEYCLOAK_ADMIN" -e ADMIN_MDP="$KEYCLOAK_ADMIN_PASSWORD" \
    -e MDP="$COMPTES_DEV_MOT_DE_PASSE" keycloak bash -c "$1"
}

# Apostrophes voulues : $ADMIN et $ADMIN_MDP sont développées dans le conteneur, pas ici
# shellcheck disable=SC2016
kcadm '/opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master \
  --user "$ADMIN" --password "$ADMIN_MDP" >/dev/null 2>&1'

for compte in alice bruno modo; do
  if kcadm "/opt/keycloak/bin/kcadm.sh create users -r epouvante -s username=$compte \
      -s email=$compte@exemple.test -s enabled=true >/dev/null 2>&1"; then
    kcadm "/opt/keycloak/bin/kcadm.sh set-password -r epouvante --username $compte --new-password \"\$MDP\""
    echo "compte $compte créé"
  else
    echo "compte $compte déjà présent : conservé, mot de passe inchangé"
  fi
done
kcadm '/opt/keycloak/bin/kcadm.sh add-roles -r epouvante --uusername modo --rolename MODERATEUR'
echo "modo : rôle MODERATEUR attribué"
