#!/usr/bin/env bash
# =============================================================================
# EXP-01 : scénarios de test du cluster Kafka (Strimzi) déployé par 1-*.yaml à 4-*.yaml.
# Chaque scénario compare le résultat obtenu au résultat attendu : PASS ou FAIL.
# Rapport : resultats/rapport-<date>.txt
#
# Usage (Git Bash ou Linux) : ./exp01.sh
# Prérequis : kubectl pointant sur le cluster (minikube -p pme), manifestes appliqués.
# =============================================================================
set -uo pipefail
export MSYS_NO_PATHCONV=1   # Git Bash : ne pas convertir /opt/... en chemins Windows

NS=exp-kafka
BOOT=evenements-kafka-bootstrap:9093
BIN=/opt/kafka/bin
CFG="--command-config /tmp/client.properties"
DIR="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$DIR/resultats"
RAPPORT="$DIR/resultats/rapport-$(date +%Y%m%d-%H%M%S).txt"
SUCCES=0; ECHECS=0

journal() { echo "$*" | tee -a "$RAPPORT"; }
client() { kubectl -n "$NS" exec "client-$1" -- sh -c "$2" 2>&1; }
verdict() { # verdict <nom> <condition vraie ?> <détail>
  if [ "$2" = "1" ]; then SUCCES=$((SUCCES + 1)); journal "  PASS  $1 — $3"
  else ECHECS=$((ECHECS + 1)); journal "  FAIL  $1 — $3"; fi
}
produire() { # produire <client> <topic> <message>... (format clé:valeur) ; envoyés sur stdin
  local qui=$1 topic=$2; shift 2
  printf '%s\n' "$@" | kubectl -n "$NS" exec -i "client-$qui" -- sh -c "timeout 60 $BIN/kafka-console-producer.sh \
    --bootstrap-server $BOOT --topic $topic $CFG --reader-property parse.key=true --reader-property key.separator=: \
    --command-property acks=all; echo CODE=\$?" 2>&1
}
consommer() { # consommer <client> <topic> <groupe> <nb max>
  # earliest : un groupe neuf lit depuis le début au lieu d'ignorer l'historique (cf. synthèse)
  client "$1" "timeout 60 $BIN/kafka-console-consumer.sh --bootstrap-server $BOOT --topic $2 $CFG \
    --group $3 --max-messages $4 --timeout-ms 15000 --command-property auto.offset.reset=earliest \
    --formatter-property print.key=true; echo CODE=\$?"
}

journal "EXP-01 Kafka (Strimzi) — $(date '+%Y-%m-%d %H:%M:%S')"
journal "Cluster : $(kubectl -n $NS get kafka evenements -o jsonpath='{.status.kafkaVersion}') · Strimzi $(kubectl -n $NS get deploy strimzi-cluster-operator -o jsonpath='{.spec.template.spec.containers[0].image}' | sed 's/.*://')"
journal ""

# --- T2 : parcours nominal ------------------------------------------------------
journal "T2 Parcours nominal : troc publie, notification consomme"
sortie=$(produire troc annonce.publiee 'a1:{"evenement":"t2","categorie":"FIGURINES"}')
verdict "T2a troc publie" "$(grep -q 'CODE=0' <<<"$sortie" && ! grep -qi 'error\|exception' <<<"$sortie" && echo 1)" "écriture acceptée"
sortie=$(consommer notification annonce.publiee notification 50)
verdict "T2b notification consomme" "$(grep -q '"evenement":"t2"' <<<"$sortie" && echo 1)" "événement t2 reçu"

# --- T3 : authentification et autorisations ---------------------------------------
journal ""
journal "T3 Sécurité : TLS, authentification SCRAM, ACL (moindre privilège)"
sortie=$(consommer troc annonce.publiee notification 1)
verdict "T3a troc ne peut pas lire" "$(grep -qi 'AuthorizationException\|Not authorized' <<<"$sortie" && echo 1)" \
  "$(grep -oiE '[A-Za-z]*AuthorizationException[^.]*' <<<"$sortie" | head -1)"
sortie=$(produire notification annonce.publiee 'x:{"evenement":"interdit"}')
verdict "T3b notification ne peut pas publier" "$(grep -qi 'AuthorizationException\|Not authorized' <<<"$sortie" && echo 1)" \
  "$(grep -oiE '[A-Za-z]*AuthorizationException[^.]*' <<<"$sortie" | head -1)"
sortie=$(produire intrus annonce.publiee 'x:{"evenement":"intrus"}')
verdict "T3c compte sans ACL refusé" "$(grep -qi 'AuthorizationException\|Not authorized' <<<"$sortie" && echo 1)" \
  "$(grep -oiE '[A-Za-z]*AuthorizationException[^.]*' <<<"$sortie" | head -1)"

# Mauvais mot de passe
client troc "sed 's/password=\"[^\"]*\"/password=\"faux\"/' /tmp/client.properties > /tmp/faux.properties" >/dev/null
sortie=$(client troc "timeout 40 $BIN/kafka-topics.sh --bootstrap-server $BOOT --command-config /tmp/faux.properties --list; echo CODE=\$?")
verdict "T3d mauvais mot de passe refusé" "$(grep -qi 'Authentication failed\|SaslAuthenticationException' <<<"$sortie" && echo 1)" \
  "$(grep -oiE 'Authentication failed[^.]*' <<<"$sortie" | head -1)"

# TLS sans authentification SASL
client troc "printf 'security.protocol=SSL\nssl.truststore.type=PEM\nssl.truststore.location=/ca/ca.crt\n' > /tmp/sans-sasl.properties" >/dev/null
sortie=$(client troc "timeout 40 $BIN/kafka-topics.sh --bootstrap-server $BOOT --command-config /tmp/sans-sasl.properties --list; echo CODE=\$?")
verdict "T3e connexion sans authentification refusée" "$(! grep -q 'annonce.publiee' <<<"$sortie" && echo 1)" "aucune métadonnée obtenue"

# Texte en clair sur le port TLS
client troc "printf 'security.protocol=PLAINTEXT\n' > /tmp/clair.properties" >/dev/null
sortie=$(client troc "timeout 40 $BIN/kafka-topics.sh --bootstrap-server $BOOT --command-config /tmp/clair.properties --list; echo CODE=\$?")
verdict "T3f connexion en clair refusée" "$(! grep -q 'annonce.publiee' <<<"$sortie" && echo 1)" "aucune métadonnée obtenue"

# --- T4 : aucun événement perdu pendant l'arrêt du consommateur ----------------------
journal ""
journal "T4 Durabilité : 5 annonces publiées pendant que le consommateur est arrêté"
consommer notification annonce.publiee notification 1000 >/dev/null   # vide le retard éventuel
produire troc annonce.publiee 't4-1:{"evenement":"t4-1"}' 't4-2:{"evenement":"t4-2"}' 't4-3:{"evenement":"t4-3"}' \
  't4-4:{"evenement":"t4-4"}' 't4-5:{"evenement":"t4-5"}' >/dev/null
sortie=$(consommer notification annonce.publiee notification 100)
recus=$(grep -c '"evenement":"t4-' <<<"$sortie")
verdict "T4 reprise au dernier offset validé" "$([ "$recus" -eq 5 ] && echo 1)" "$recus événement(s) reçu(s) sur 5, sans doublon"

# --- T5 : panne d'un broker pendant la production --------------------------------------
journal ""
journal "T5 Tolérance aux pannes : arrêt brutal d'un broker pendant l'envoi de 30 000 messages (acks=all)"
avant=$(client banc "$BIN/kafka-get-offsets.sh --bootstrap-server $BOOT $CFG --topic exp.charge" | awk -F: '/^exp.charge/ {s+=$3} END {print s+0}')
kubectl -n "$NS" exec client-banc -- sh -c "$BIN/kafka-producer-perf-test.sh --topic exp.charge --num-records 30000 \
  --record-size 512 --throughput 1000 --bootstrap-server $BOOT $CFG --producer-props acks=all > /tmp/t5.log 2>&1; echo FIN >> /tmp/t5.log" &
PERF=$!
sleep 10
debut_panne=$(date +%s)
journal "  arrêt brutal de evenements-mixte-0 (kubectl delete --grace-period=0 --force)"
kubectl -n "$NS" delete pod evenements-mixte-0 --grace-period=0 --force >/dev/null 2>&1
wait $PERF
kubectl -n "$NS" wait pod evenements-mixte-0 --for=condition=Ready --timeout=300s >/dev/null 2>&1
journal "  broker de retour en $(( $(date +%s) - debut_panne )) s"
journal "  $(client banc 'tail -3 /tmp/t5.log | grep "records sent"')"
apres=$(client banc "$BIN/kafka-get-offsets.sh --bootstrap-server $BOOT $CFG --topic exp.charge" | awk -F: '/^exp.charge/ {s+=$3} END {print s+0}')
erreurs=$(client banc "grep -c ' ERROR ' /tmp/t5.log || true")
reprises=$(client banc "grep -c 'NOT_LEADER_OR_FOLLOWER' /tmp/t5.log || true")
verdict "T5 aucun message perdu ni dupliqué" "$([ $((apres - avant)) -eq 30000 ] && echo 1)" \
  "$((apres - avant)) messages écrits sur 30 000 ; $erreurs erreur(s), $reprises envoi(s) relancé(s) vers le nouveau leader"

# --- T6 : débit et latence ----------------------------------------------------------------
journal ""
journal "T6 Débit : 200 000 messages de 512 octets, acks=all, TLS + SCRAM"
journal "  producteur : $(client banc "$BIN/kafka-producer-perf-test.sh --topic exp.charge --num-records 200000 --record-size 512 \
  --throughput -1 --bootstrap-server $BOOT $CFG --producer-props acks=all 2>/dev/null | tail -1")"
journal "  consommateur : $(client banc "$BIN/kafka-consumer-perf-test.sh --bootstrap-server $BOOT $CFG --topic exp.charge \
  --group banc --num-records 200000 --timeout 60000 2>/dev/null | tail -1")"
journal "  (colonnes consommateur : début, fin, Mo lus, Mo/s, messages lus, messages/s, ...)"

journal ""
journal "Bilan : $SUCCES PASS, $ECHECS FAIL"
[ "$ECHECS" -eq 0 ]
