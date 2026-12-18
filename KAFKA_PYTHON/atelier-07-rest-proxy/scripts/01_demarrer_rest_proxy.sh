#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 01_demarrer_rest_proxy.sh — Démarre REST Proxy en arrière-plan et attend que
# son API réponde.
# Prérequis : cluster de l'atelier 1 démarré, Confluent installé (atelier 6).
# Schema Registry n'est nécessaire que pour les messages Avro (étape 5).
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"
cd "$(dirname "$0")/.."

if [ ! -x "$CONFLUENT_HOME/bin/kafka-rest-start" ]; then
  echo "!! $CONFLUENT_HOME/bin/kafka-rest-start introuvable : lancez d'abord"
  echo "   ../atelier-06-schema-registry/scripts/01_installer_confluent.sh"
  exit 1
fi

if pgrep -f 'kafka-rest.properties' > /dev/null; then
  echo ">> REST Proxy tourne déjà"
else
  mkdir -p "$REST_LOGS"
  echo ">> Démarrage de REST Proxy"
  LOG_DIR="$REST_LOGS" "$CONFLUENT_HOME/bin/kafka-rest-start" -daemon \
    "$PWD/config/kafka-rest.properties"
fi

echo ">> Attente de l'API sur $REST_URL (jusqu'à 60 s)..."
for _ in $(seq 1 60); do
  if curl -sf "$REST_URL/v3/clusters" > /dev/null; then
    echo ">> REST Proxy est prêt. Cluster :"
    curl -s "$REST_URL/v3/clusters" | jq -r '.data[0].cluster_id'
    exit 0
  fi
  sleep 1
done
echo "!! REST Proxy ne répond pas : consultez les journaux dans $REST_LOGS"
exit 1
