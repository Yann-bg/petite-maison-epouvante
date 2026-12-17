#!/usr/bin/env bash
# =============================================================================
# Comptes de démonstration du realm epouvante sur le cluster (profil Minikube pme), pour se connecter
# depuis le navigateur sur https://epouvante.local.
#
#   alice  MEMBRE
#   bruno  MEMBRE
#   modo   MODERATEUR    (donc aussi MEMBRE : rôle composite)
#
# Mot de passe commun tiré au hasard à la première exécution et rangé dans le Secret comptes-demo
# (namespace epouvante) : jamais écrit dans le dépôt ni affiché par ce script. Pour le lire :
#   Git Bash   : kubectl -n epouvante get secret comptes-demo -o jsonpath='{.data.password}' | base64 -d; echo
#   PowerShell : $b = kubectl -n epouvante get secret comptes-demo -o jsonpath='{.data.password}'; [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($b))
# Relançable : un compte existant est conservé tel quel.
#
# Usage (Git Bash ou Linux) : bash k8s/comptes-demo.sh
# Prérequis : cluster déployé (k8s/minikube.sh), kubectl, curl, openssl, python. Port local utilisé : 18180.
# =============================================================================
set -euo pipefail
export MSYS_NO_PATHCONV=1

NS=epouvante
PORT=18180
# Sorties de curl écrites dans un fichier de travail : curl pour Windows ne sait pas écrire dans /dev/null (code 23)
TRAVAIL="$(mktemp -d)"
# Git Bash : chemin au format C:/... pour curl et python, programmes Windows qui ignorent /tmp
command -v cygpath >/dev/null 2>&1 && TRAVAIL="$(cygpath -m "$TRAVAIL")"
for c in python3 python; do "$c" -c 'import sys' >/dev/null 2>&1 && PY=$c && break; done
: "${PY:?python introuvable}"
json() { "$PY" -c "import json,sys; d=json.load(sys.stdin); print($1)"; } # json '<expression sur d>'

# L'API d'administration n'est pas exposée par l'Ingress : accès par redirection de port vers le service
kubectl -n "$NS" port-forward svc/keycloak "$PORT:8080" >/dev/null 2>&1 &
PID=$!
trap 'kill "$PID" 2>/dev/null; rm -rf "$TRAVAIL"' EXIT
for _ in $(seq 30); do
  curl -s -o "$TRAVAIL/reponse" "http://localhost:$PORT/realms/epouvante" && break
  sleep 1
done

# Mot de passe commun : créé une seule fois, puis relu dans le Secret
if ! kubectl -n "$NS" get secret comptes-demo >/dev/null 2>&1; then
  openssl rand -hex 12 | tr -d '\r\n' > "$TRAVAIL/mdp"
  kubectl -n "$NS" create secret generic comptes-demo --from-file=password="$TRAVAIL/mdp" >/dev/null
  echo "Secret comptes-demo créé"
fi
kubectl -n "$NS" get secret comptes-demo -o jsonpath='{.data.password}' | base64 -d > "$TRAVAIL/mdp"

ADMIN=$(kubectl -n "$NS" get secret keycloak-admin -o jsonpath='{.data.username}' | base64 -d)
kubectl -n "$NS" get secret keycloak-admin -o jsonpath='{.data.password}' | base64 -d > "$TRAVAIL/admin-mdp"
JETON=$(curl -s "http://localhost:$PORT/realms/master/protocol/openid-connect/token" -d grant_type=password \
  -d client_id=admin-cli --data-urlencode "username=$ADMIN" --data-urlencode "password@$TRAVAIL/admin-mdp" \
  | json "d['access_token']")
api() { # api <méthode> <chemin> [options curl supplémentaires]
  local methode=$1 chemin=$2; shift 2
  curl -s -X "$methode" "http://localhost:$PORT/admin/realms/$NS$chemin" -H "Authorization: Bearer $JETON" \
    -H 'Content-Type: application/json' "$@"
}

for compte in alice bruno modo; do
  "$PY" -c "import json,sys; print(json.dumps({'username':sys.argv[1],'email':sys.argv[1]+'@exemple.test','emailVerified':True,'enabled':True,'credentials':[{'type':'password','value':open(sys.argv[2]).read().strip(),'temporary':False}]}))" \
    "$compte" "$TRAVAIL/mdp" > "$TRAVAIL/compte.json"
  code=$(api POST /users -o "$TRAVAIL/reponse" -w '%{http_code}' -d @"$TRAVAIL/compte.json")
  case "$code" in
    201) echo "compte $compte créé" ;;
    409) echo "compte $compte déjà présent : conservé" ;;
    *) echo "compte $compte : échec (HTTP $code)" >&2; exit 1 ;;
  esac
done

# MODERATEUR attribué à modo (attribution répétée sans effet)
id=$(api GET "/users?exact=true&username=modo" | json "d[0]['id']")
api GET /roles/MODERATEUR | "$PY" -c "import json,sys; print(json.dumps([json.load(sys.stdin)]))" > "$TRAVAIL/role.json"
code=$(api POST "/users/$id/role-mappings/realm" -o "$TRAVAIL/reponse" -w '%{http_code}' -d @"$TRAVAIL/role.json")
[[ "$code" = 204 ]] || { echo "modo : attribution de MODERATEUR en échec (HTTP $code)" >&2; exit 1; }
echo "modo : rôle MODERATEUR attribué"

cat <<FIN

Connexion sur https://epouvante.local avec alice, bruno ou modo.
Mot de passe (Git Bash) : kubectl -n $NS get secret comptes-demo -o jsonpath='{.data.password}' | base64 -d; echo
FIN
