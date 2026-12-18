#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 04_demarrer_connect.sh — Prépare la configuration du worker Kafka Connect
# (mode distribué) et le démarre en arrière-plan.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"
cd "$(dirname "$0")/.."

# La configuration est générée à partir du modèle : on y écrit le chemin des plugins
sed "s|__PLUGINS_DIR__|$PLUGINS_DIR|" config/connect-distributed.properties.modele \
  > config/connect-distributed.properties

if pgrep -f 'connect-distributed.properties' > /dev/null; then
  echo ">> Le worker Kafka Connect tourne déjà"
else
  mkdir -p "$CONNECT_LOGS"
  echo ">> Démarrage du worker Kafka Connect"
  LOG_DIR="$CONNECT_LOGS" "$KAFKA_HOME/bin/connect-distributed.sh" -daemon \
    "$PWD/config/connect-distributed.properties"
fi

echo ">> Attente de l'API REST sur $CONNECT_URL (jusqu'à 60 s)..."
for _ in $(seq 1 60); do
  if curl -sf "$CONNECT_URL/" > /dev/null; then
    echo ">> Kafka Connect est prêt :"
    curl -s "$CONNECT_URL/"; echo
    exit 0
  fi
  sleep 1
done
echo "!! L'API REST ne répond pas : consultez $CONNECT_LOGS/connect.log"
exit 1
