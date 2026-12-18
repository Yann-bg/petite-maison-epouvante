#!/usr/bin/env bash
# =============================================================================
# Vérification du déploiement sur le cluster (profil Minikube pme) : chaque affirmation de k8s/README.md
# est rejouée ici et comparée au résultat attendu (PASS ou FAIL).
#   A. pods sains et durcis          B. admission (Pod Security, Kyverno)
#   C. Ingress : TLS, en-têtes, routes, limitation de débit
#   D. parcours de bout en bout : connexion OIDC (code + PKCE) par HTTPS, annonce, notification
#   E. NetworkPolicies               F. import idempotent du realm
# Rapport : k8s/resultats/verification-<date>.txt
#
# Usage (Git Bash ou Linux) : bash k8s/verifier.sh
# Prérequis : cluster déployé (k8s/minikube.sh), kubectl, curl, openssl, python.
# Ports locaux utilisés : 18080 et 18443 (Traefik), 8180 (Keycloak, administration), 19404 (Extra Metrics).
# =============================================================================
set -uo pipefail
export MSYS_NO_PATHCONV=1

NS=epouvante
DIR="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$DIR/resultats"
RAPPORT="$DIR/resultats/verification-$(date +%Y%m%d-%H%M%S).txt"
TRAVAIL="$(mktemp -d)"
# Git Bash : chemin au format C:/... pour curl, openssl et python, programmes Windows qui ignorent /tmp
command -v cygpath >/dev/null 2>&1 && TRAVAIL="$(cygpath -m "$TRAVAIL")"
SUCCES=0; ECHECS=0
for c in python3 python; do "$c" -c 'import sys' >/dev/null 2>&1 && PY=$c && break; done
: "${PY:?python introuvable}"

journal() { echo "$*" | tee -a "$RAPPORT"; }
verdict() { # verdict <nom> <1 si conforme> <détail>
  if [[ "$2" = "1" ]]; then SUCCES=$((SUCCES + 1)); journal "  PASS  $1 — $3"
  else ECHECS=$((ECHECS + 1)); journal "  FAIL  $1 — $3"; fi
}
oui() { "$@" >/dev/null 2>&1 && echo 1 || echo 0; }
non() { "$@" >/dev/null 2>&1 && echo 0 || echo 1; }
json() { "$PY" -c "import json,sys; d=json.load(sys.stdin); print($1)"; } # json '<expression sur d>'

PIDS=()
nettoyer() { for p in "${PIDS[@]}"; do kill "$p" 2>/dev/null; done; rm -rf "$TRAVAIL"; }
trap nettoyer EXIT
rediriger() { # rediriger <namespace> <ressource> <port local>:<port distant>
  kubectl -n "$1" port-forward "$2" "$3" >/dev/null 2>&1 & PIDS+=($!)
}
rediriger traefik svc/traefik 18443:443
rediriger traefik svc/traefik 18080:80
rediriger "$NS" svc/keycloak 8180:8080
rediriger "$NS" deploy/evenements-extra-metrics 19404:9404
sleep 5

# Autorité locale du cluster : le navigateur (et curl) ne font confiance qu'à elle
kubectl -n cert-manager get secret epouvante-ac -o jsonpath='{.data.ca\.crt}' | base64 -d > "$TRAVAIL/ac.crt"
# Toute connexion HTTPS part vers Traefik (127.0.0.1:18443) en gardant le nom demandé (SNI, Host).
# --ssl-no-revoke : curl de Git Bash (Schannel) exige sinon une liste de révocation, que l'AC locale ne publie pas.
https() { curl -s --ssl-no-revoke --cacert "$TRAVAIL/ac.crt" --connect-to ::127.0.0.1:18443 "$@"; }

journal "Vérification du déploiement — $(date '+%Y-%m-%d %H:%M:%S') — contexte $(kubectl config current-context)"

# --- A. Pods ----------------------------------------------------------------------------------------------
journal ""
journal "A. Pods du namespace $NS"
kubectl -n "$NS" get pods -o json > "$TRAVAIL/pods.json"
nonprets=$(json "' '.join(p['metadata']['name'] for p in d['items'] if p['status']['phase']!='Succeeded' and not all(c.get('ready') for c in p['status'].get('containerStatuses',[])))" < "$TRAVAIL/pods.json")
total=$(json "len([p for p in d['items'] if p['status']['phase']!='Succeeded'])" < "$TRAVAIL/pods.json")
verdict "A1 pods prêts" "$([[ -z "$nonprets" ]] && echo 1)" "$total pods en service ${nonprets:+, non prêts : $nonprets}"
fautifs=$(json "' '.join(p['metadata']['name']+'/'+c['name'] for p in d['items'] for c in p['spec']['containers']+p['spec'].get('initContainers',[]) if not (c.get('securityContext',{}).get('readOnlyRootFilesystem') and (c.get('securityContext',{}).get('runAsNonRoot') or p['spec'].get('securityContext',{}).get('runAsNonRoot')) and 'ALL' in c.get('securityContext',{}).get('capabilities',{}).get('drop',[])))" < "$TRAVAIL/pods.json")
conteneurs=$(json "sum(len(p['spec']['containers'])+len(p['spec'].get('initContainers',[])) for p in d['items'])" < "$TRAVAIL/pods.json")
verdict "A2 conteneurs durcis" "$([[ -z "$fautifs" ]] && echo 1)" "$conteneurs conteneurs : non root, racine en lecture seule, aucune capacité ${fautifs:+; écarts : $fautifs}"
hpa=$(kubectl -n "$NS" get hpa -o jsonpath='{range .items[*]}{.metadata.name}={.status.currentMetrics[0].resource.current.averageUtilization}% {end}')
verdict "A3 HPA alimentés en métriques" "$(grep -qE '^(\S+=[0-9]+% ){3}$' <<<"$hpa" && echo 1)" "$hpa"

# --- B. Admission -------------------------------------------------------------------------------------------
journal ""
journal "B. Contrôles d'admission (requêtes simulées : --dry-run=server)"
pod() { # pod <nom> <image> <runAsNonRoot> <readOnlyRootFilesystem>
  cat <<YAML
apiVersion: v1
kind: Pod
metadata: { name: $1, namespace: $NS }
spec:
  securityContext: { runAsNonRoot: $3, seccompProfile: { type: RuntimeDefault } }
  containers:
    - name: c
      image: $2
      securityContext: { readOnlyRootFilesystem: $4, allowPrivilegeEscalation: false, capabilities: { drop: [ALL] } }
      resources: { requests: { cpu: 10m, memory: 16Mi }, limits: { memory: 32Mi } }
YAML
}
# Image déployée par la CI (GHCR, signée, désignée par son empreinte) : seule une image signée est admise
IMAGE_OK=$(kubectl -n "$NS" get deploy troc -o jsonpath='{.spec.template.spec.containers[0].image}')
sortie=$(pod essai-conforme "$IMAGE_OK" true true | kubectl apply --dry-run=server -f - 2>&1)
verdict "B1 pod conforme accepté" "$(grep -q created <<<"$sortie" && echo 1)" "$sortie"
sortie=$(pod essai-root "$IMAGE_OK" false true | kubectl apply --dry-run=server -f - 2>&1)
verdict "B2 pod root refusé" "$(grep -q 'violates PodSecurity "restricted' <<<"$sortie" && echo 1)" "$(grep -o 'violates PodSecurity[^:]*' <<<"$sortie")"
sortie=$(pod essai-registre docker.io/library/nginx:1.29 true true | kubectl apply --dry-run=server -f - 2>&1)
verdict "B3 image d'un registre non autorisé refusée" "$(grep -q 'Image non autorisée' <<<"$sortie" && echo 1)" "$(grep -o 'Image non autorisée[^"]*' <<<"$sortie" | head -1)"
sortie=$(pod essai-ecriture "$IMAGE_OK" true false | kubectl apply --dry-run=server -f - 2>&1)
verdict "B4 racine modifiable refusée" "$(grep -q 'lecture seule' <<<"$sortie" && echo 1)" "$(grep -o 'conteneurs-durcis' <<<"$sortie" | head -1)"
sortie=$(kubectl -n "$NS" create deployment essai-sans-sonde --image="$IMAGE_OK" --dry-run=server 2>&1)
verdict "B5 Deployment sans sonde refusé" "$(grep -q 'sondes-obligatoires' <<<"$sortie" && echo 1)" "$(grep -o 'readinessProbe et livenessProbe' <<<"$sortie" | head -1)"
# Image du projet présente sur GHCR mais non signée : l'artefact de signature Cosign de troc lui-même
# (tag sha256-<empreinte>), poussé par la CI à côté de l'image, et jamais signé.
NON_SIGNEE="${IMAGE_OK%%:*}:sha256-${IMAGE_OK##*@sha256:}"
sortie=$(pod essai-non-signee "$NON_SIGNEE" true true | kubectl apply --dry-run=server -f - 2>&1)
verdict "B6 image non signée refusée" "$(grep -q 'doit être signée' <<<"$sortie" && echo 1)" "$(grep -o 'Policy images-signees failed' <<<"$sortie" | head -1)"

# --- C. Ingress ------------------------------------------------------------------------------------------------
journal ""
journal "C. Point d'entrée (Traefik) et TLS"
# HTTP en clair volontaire : on vérifie qu'il est redirigé vers HTTPS (C1)
code=$(curl -s -o /dev/null -D - --connect-to ::127.0.0.1:18080 http://epouvante.local/ | grep -iE '^(HTTP|location)' | tr -d '\r' | tr '\n' ' ') # NOSONAR S5332
verdict "C1 HTTP redirigé vers HTTPS" "$(grep -qiE '30[18] .*location: https://epouvante.local/' <<<"$code" && echo 1)" "$code" # NOSONAR S5332 : contrôle de la redirection HTTP vers HTTPS
verdict "C2 TLS 1.2 refusé" "$(non https --tls-max 1.2 -o /dev/null https://epouvante.local/)" "connexion TLS 1.2 impossible"
emetteur=$(openssl s_client -connect 127.0.0.1:18443 -servername epouvante.local -tls1_3 </dev/null 2>/dev/null \
  | openssl x509 -noout -issuer -ext subjectAltName 2>/dev/null | tr -d '\r' | tr '\n' ' ')
verdict "C3 certificat de l'autorité du cluster, TLS 1.3" "$(grep -q 'epouvante.local' <<<"$emetteur" && grep -q 'auth.epouvante.local' <<<"$emetteur" && echo 1)" "$emetteur"
https -D "$TRAVAIL/entetes.txt" -o /dev/null https://epouvante.local/
hsts=$(grep -i '^strict-transport-security' "$TRAVAIL/entetes.txt" | tr -d '\r')
verdict "C4 HSTS" "$(grep -qi 'max-age=31536000; includeSubDomains' <<<"$hsts" && echo 1)" "$hsts"
verdict "C5 CSP à nonce de l'interface" "$(grep -qi "^content-security-policy:.*script-src 'self' 'nonce-" "$TRAVAIL/entetes.txt" && echo 1)" "en-tête Content-Security-Policy présent"
code=$(https -o "$TRAVAIL/annonces.json" -w '%{http_code}' https://epouvante.local/api/troc/annonces)
verdict "C6 /api/troc public (US-01)" "$([[ "$code" = 200 ]] && echo 1)" "GET /api/troc/annonces : $code"
code=$(https -o /dev/null -w '%{http_code}' https://epouvante.local/api/notifications)
verdict "C7 /api/notifications sans jeton refusé" "$([[ "$code" = 401 ]] && echo 1)" "GET /api/notifications : $code"
iss=$(https https://auth.epouvante.local/realms/epouvante/.well-known/openid-configuration | json "d['issuer']")
verdict "C8 émetteur public de Keycloak" "$([[ "$iss" = https://auth.epouvante.local/realms/epouvante ]] && echo 1)" "$iss"
code=$(https -o /dev/null -w '%{http_code}' https://auth.epouvante.local/admin/master/console/)
verdict "C9 console d'administration non exposée" "$([[ "$code" = 404 ]] && echo 1)" "GET /admin : $code"
# Rafale lancée depuis un pod (namespace default) : par kubectl port-forward, le débit plafonne sous la limite.
# Traefik compte par adresse source : toutes ces requêtes viennent du même pod.
ip_traefik=$(kubectl -n traefik get svc traefik -o jsonpath='{.spec.clusterIP}')
kubectl -n default run "rafale-$(date +%s)" --rm -i --restart=Never --quiet --image=curlimages/curl:8.24.0 --command -- \
  sh -c "seq 400 | xargs -P 50 -I{} curl -sk -o /dev/null -w '%{http_code}\\n' --resolve epouvante.local:443:$ip_traefik https://epouvante.local/api/troc/annonces" \
  > "$TRAVAIL/rafale.txt" 2>&1
refus=$(grep -c '^429' "$TRAVAIL/rafale.txt"); acceptes=$(grep -c '^200' "$TRAVAIL/rafale.txt")
verdict "C10 limitation de débit" "$([[ "$refus" -gt 0 ]] && [[ "$acceptes" -ge 100 ]] && echo 1)" "400 requêtes, 50 en parallèle, depuis une même adresse : $acceptes × 200, $refus × 429"
sleep 3 # le seau de la limitation se remplit à nouveau avant le parcours

# --- D. Parcours de bout en bout --------------------------------------------------------------------------------
journal ""
journal "D. Parcours complet par HTTPS : connexion, centres d'intérêt, annonce, notification"
# Le Job tourne après chaque synchronisation (crochet PostSync) : l'attendre s'il est en cours
kubectl -n "$NS" wait --for=condition=complete job/keycloak-import-realm --timeout=300s >/dev/null 2>&1
etat_job=$(kubectl -n "$NS" get job keycloak-import-realm -o jsonpath='{.status.succeeded}')
verdict "D1 realm importé par keycloak-config-cli" "$([[ "$etat_job" = 1 ]] && echo 1)" "Job keycloak-import-realm : succeeded=$etat_job"

ADMIN=$(kubectl -n "$NS" get secret keycloak-admin -o jsonpath='{.data.username}' | base64 -d)
kubectl -n "$NS" get secret keycloak-admin -o jsonpath='{.data.password}' | base64 -d > "$TRAVAIL/admin-mdp"
jeton_admin() {
  curl -s http://localhost:8180/realms/master/protocol/openid-connect/token -d grant_type=password \
    -d client_id=admin-cli --data-urlencode "username=$ADMIN" --data-urlencode "password@$TRAVAIL/admin-mdp" \
    | json "d['access_token']"
}
admin() { # admin <méthode> <chemin> [corps JSON]
  curl -s -X "$1" "http://localhost:8180/admin/realms/epouvante$2" -H "Authorization: Bearer $(jeton_admin)" \
    -H 'Content-Type: application/json' ${3:+-d "$3"}
}
suffixe=$(date +%s)
openssl rand -hex 16 | tr -d '\r\n' > "$TRAVAIL/mdp-membres" # mot de passe des comptes de test, jamais affiché
creer_compte() { # creer_compte <identifiant>
  "$PY" -c "import json,sys; print(json.dumps({'username':sys.argv[1],'email':sys.argv[1]+'@exemple.test','enabled':True,'credentials':[{'type':'password','value':open(sys.argv[2]).read().strip(),'temporary':False}]}))" \
    "$1" "$TRAVAIL/mdp-membres" > "$TRAVAIL/compte.json"
  curl -s -o /dev/null -w '%{http_code}' -X POST http://localhost:8180/admin/realms/epouvante/users \
    -H "Authorization: Bearer $(jeton_admin)" -H 'Content-Type: application/json' -d @"$TRAVAIL/compte.json"
}
c1=$(creer_compte "alice-$suffixe"); c2=$(creer_compte "bruno-$suffixe")
verdict "D2 comptes de test créés (API d'administration)" "$([[ "$c1$c2" = 201201 ]] && echo 1)" "alice-$suffixe : $c1, bruno-$suffixe : $c2"

# Connexion comme un navigateur : autorisation (PKCE S256), formulaire de Keycloak, code, échange du code
connexion() { # connexion <identifiant> → jeton d'accès
  local verif defi pot action code
  verif=$(openssl rand -base64 48 | tr '+/' '-_' | tr -d '=\r\n') # openssl sous Windows finit par \r\n
  defi=$(printf '%s' "$verif" | openssl dgst -sha256 -binary | openssl base64 -A | tr '+/' '-_' | tr -d '=')
  pot="$TRAVAIL/cookies-$1"
  action=$(https -c "$pot" "https://auth.epouvante.local/realms/epouvante/protocol/openid-connect/auth?client_id=epouvante-frontend&response_type=code&scope=openid&redirect_uri=https%3A%2F%2Fepouvante.local%2F&state=essai&code_challenge=$defi&code_challenge_method=S256" \
    | grep -o 'action="[^"]*"' | head -1 | sed -e 's/^action="//' -e 's/"$//' -e 's/&amp;/\&/g')
  code=$(https -b "$pot" -c "$pot" -o /dev/null -w '%{redirect_url}' "$action" --data-urlencode "username=$1" \
    --data-urlencode "password@$TRAVAIL/mdp-membres" | sed -n 's/.*[?&]code=\([^&]*\).*/\1/p')
  https https://auth.epouvante.local/realms/epouvante/protocol/openid-connect/token -d grant_type=authorization_code \
    -d client_id=epouvante-frontend --data-urlencode "redirect_uri=https://epouvante.local/" -d "code=$code" \
    -d "code_verifier=$verif" | json "d.get('access_token','')"
}
JA=$(connexion "alice-$suffixe"); JB=$(connexion "bruno-$suffixe")
aud=$(cut -d. -f2 <<<"$JA" | tr '_-' '/+' | "$PY" -c "import base64,json,sys; s=sys.stdin.read().strip(); print(json.loads(base64.b64decode(s+'='*(-len(s)%4)))['aud'])" 2>/dev/null)
verdict "D3 connexion code + PKCE par HTTPS" "$([[ -n "$JA" ]] && [[ -n "$JB" ]] && echo 1)" "jetons obtenus ; audiences : $aud"
code=$(https -o /dev/null -w '%{http_code}' -X PUT https://epouvante.local/api/notifications/centres-interet \
  -H "Authorization: Bearer $JA" -H 'Content-Type: application/json' -d '{"categories":["FIGURINES"]}')
verdict "D4 centres d'intérêt enregistrés (US-05)" "$([[ "$code" = 200 ]] && echo 1)" "PUT centres-interet : $code"
titre="Figurine Orc du festival $suffixe"
# Corps écrit dans un fichier : passé en argument, le texte accentué serait réencodé par Windows
printf '{"titre":"%s","description":"Figurine de 30 cm, boîte d%sorigine, jamais déballée.","type":"DON","categorie":"FIGURINES","etat":"NEUF"}' \
  "$titre" "'" > "$TRAVAIL/annonce.json"
reponse=$(https -w ' %{http_code}' -X POST https://epouvante.local/api/troc/annonces -H "Authorization: Bearer $JB" \
  -H 'Content-Type: application/json' --data-binary @"$TRAVAIL/annonce.json")
verdict "D5 annonce publiée (US-02, US-03)" "$(grep -q '"statut":"PUBLIEE".* 201$' <<<"$reponse" && echo 1)" "$reponse"
debut=$(date +%s); recue=0
while [[ $(( $(date +%s) - debut )) -lt 30 ]]; do
  if grep -q "$titre" <<<"$(https https://epouvante.local/api/notifications -H "Authorization: Bearer $JA")"; then recue=1; break; fi
  sleep 1
done
verdict "D6 notification reçue (US-06) : troc → Kafka (TLS, SCRAM) → notification" "$recue" "délai mesuré ≤ $(( $(date +%s) - debut )) s"
sleep 31 # Extra Metrics relève les offsets toutes les 30 s
# Par partition, -1 signifie « aucun offset validé » (partition jamais consommée) : la somme du groupe ne compte
# que les partitions consommées. Attendu : au moins un message validé, retard nul.
metriques=$(curl -s localhost:19404/metrics)
retard=$(grep -E '^kafka_consumergroup_lag_sum\{consumergroup="notification"' <<<"$metriques" | awk '{print $2}')
valides=$(grep -E '^kafka_consumergroup_current_offset_sum\{consumergroup="notification"' <<<"$metriques" | awk '{print $2}')
verdict "D7 retard du groupe notification mesuré (Extra Metrics)" "$(awk -v r="$retard" -v v="$valides" 'BEGIN {print (r != "" && r + 0 == 0 && v + 0 >= 1) ? 1 : 0}')" \
  "kafka_consumergroup_lag_sum = $retard, offsets validés = $valides"

# Comptes de test supprimés : le realm ne garde que les comptes réels
for compte in "alice-$suffixe" "bruno-$suffixe"; do
  id=$(admin GET "/users?exact=true&username=$compte" | json "d[0]['id'] if d else ''")
  [[ -n "$id" ]] && admin DELETE "/users/$id" >/dev/null
done

# --- E. NetworkPolicies -------------------------------------------------------------------------------------------
journal ""
journal "E. Flux réseau (connexion TCP depuis un pod, délai 3 s)"
tcp() { kubectl -n "$NS" exec "deploy/$1" -- nc -z -w 3 "$2" "$3" >/dev/null 2>&1; }
verdict "E1 troc → sa base" "$(oui tcp troc troc-db-rw 5432)" "troc-db-rw:5432 joignable"
verdict "E2 troc → base de notification" "$(non tcp troc notification-db-rw 5432)" "notification-db-rw:5432 bloqué"
verdict "E3 troc → Kafka" "$(oui tcp troc evenements-kafka-bootstrap 9093)" "evenements-kafka-bootstrap:9093 joignable"
verdict "E4 troc → Keycloak (JWKS)" "$(oui tcp troc keycloak 8080)" "keycloak:8080 joignable"
verdict "E5 troc → Internet" "$(non tcp troc 1.1.1.1 443)" "1.1.1.1:443 bloqué"
verdict "E6 interface → base du troc" "$(non tcp frontend troc-db-rw 5432)" "troc-db-rw:5432 bloqué"
verdict "E7 interface → Kafka" "$(non tcp frontend evenements-kafka-bootstrap 9093)" "evenements-kafka-bootstrap:9093 bloqué"
verdict "E8 interface → Keycloak" "$(non tcp frontend keycloak 8080)" "keycloak:8080 bloqué"
verdict "E9 notification → base du troc" "$(non tcp notification troc-db-rw 5432)" "troc-db-rw:5432 bloqué"

# --- F. Import idempotent du realm ----------------------------------------------------------------------------------
journal ""
journal "F. Dérive de configuration du realm corrigée par le Job d'import"
admin GET "" | "$PY" -c "import json,sys; d=json.load(sys.stdin); d['accessTokenLifespan']=3600; print(json.dumps(d))" > "$TRAVAIL/realm.json"
curl -s -o /dev/null -X PUT http://localhost:8180/admin/realms/epouvante -H "Authorization: Bearer $(jeton_admin)" \
  -H 'Content-Type: application/json' -d @"$TRAVAIL/realm.json"
avant=$(admin GET "" | json "d['accessTokenLifespan']")
# Ce que fait Argo CD à chaque synchronisation (crochet PostSync) : le Job est recréé
kubectl -n "$NS" get job keycloak-import-realm -o json | "$PY" -c "
import json,sys; j=json.load(sys.stdin); m=j['metadata']
for k in ('uid','resourceVersion','creationTimestamp','managedFields','generation'): m.pop(k,None)
m.get('labels',{}).pop('controller-uid',None); m.get('labels',{}).pop('batch.kubernetes.io/controller-uid',None)
j['spec'].pop('selector',None); t=j['spec']['template']['metadata'].get('labels',{})
for k in list(t):
    if 'controller-uid' in k or k in ('job-name','batch.kubernetes.io/job-name'): t.pop(k)
j.pop('status',None); print(json.dumps(j))" > "$TRAVAIL/job.json"
kubectl replace --force -f "$TRAVAIL/job.json" >/dev/null 2>&1
kubectl -n "$NS" wait --for=condition=complete job/keycloak-import-realm --timeout=300s >/dev/null 2>&1
apres=$(admin GET "" | json "d['accessTokenLifespan']")
verdict "F1 modification faite hors du dépôt annulée" "$([[ "$avant" = 3600 ]] && [[ "$apres" = 300 ]] && echo 1)" "accessTokenLifespan : $avant après modification, $apres après l'import"

journal ""
journal "Résultat : $SUCCES PASS, $ECHECS FAIL — rapport : $RAPPORT"
[[ "$ECHECS" -eq 0 ]]
