#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 04_demarrer_cluster_securise.sh — Démarre les nœuds du cluster sécurisé.
# Usage : ./04_demarrer_cluster_securise.sh      (les 3 nœuds)
#         ./04_demarrer_cluster_securise.sh 2    (seulement le nœud 2)
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

for N in ${1:-1 2 3}; do
  if pgrep -f "server-securise-$N.properties" > /dev/null; then
    echo ">> Le nœud sécurisé $N tourne déjà"; continue
  fi
  mkdir -p "$SECU_LOGS/node-$N"
  echo ">> Démarrage du nœud sécurisé $N"
  LOG_DIR="$SECU_LOGS/node-$N" "$KAFKA_HOME/bin/kafka-server-start.sh" -daemon \
    "$SECU_CONFIG/server-securise-$N.properties"
done

echo ">> Attente du quorum (jusqu'à 60 s)..."
for _ in $(seq 1 30); do
  if "$KAFKA_HOME/bin/kafka-metadata-quorum.sh" --bootstrap-server "$BS_SECU" \
       --command-config "$SECU_CLIENTS/admin.properties" describe --status 2>/dev/null; then
    exit 0
  fi
  sleep 2
done
echo "!! Le cluster ne répond pas : voir $SECU_LOGS/node-*/server.log"
exit 1
