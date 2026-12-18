#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 02_demarrer_noeud_avec_exporter.sh — Démarre UN nœud Kafka avec l'exporteur JMX.
# Usage : ./02_demarrer_noeud_avec_exporter.sh 2
# Le nœud N publie ses métriques sur http://localhost:707N/metrics
# Le nœud doit être arrêté avant (voir 03_redemarrer_cluster_avec_exporter.sh).
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"
cd "$(dirname "$0")/.."

N="${1:?Usage : $0 <numéro du nœud : 1, 2 ou 3>}"
PORT=$((JMX_EXPORTER_PORT_BASE + N))
CONFIG_EXPORTER="$PWD/config/kafka-jmx-exporter.yml"

if pgrep -f "config/cluster/server-$N.properties" > /dev/null; then
  echo "!! Le nœud $N tourne déjà : arrêtez-le d'abord"; exit 1
fi
[ -f "$JMX_EXPORTER_JAR" ] || { echo "!! Lancez d'abord 01_installer_jmx_exporter.sh"; exit 1; }

mkdir -p "$KAFKA_APP_LOGS/node-$N"
echo ">> Démarrage du nœud $N, exporteur sur le port $PORT"
# KAFKA_OPTS : options supplémentaires passées à la JVM par kafka-server-start.sh.
# -javaagent:<jar>=<port>:<fichier de règles>
KAFKA_OPTS="-javaagent:$JMX_EXPORTER_JAR=$PORT:$CONFIG_EXPORTER" \
LOG_DIR="$KAFKA_APP_LOGS/node-$N" \
  "$KAFKA_HOME/bin/kafka-server-start.sh" -daemon "$KAFKA_HOME/config/cluster/server-$N.properties"

for _ in $(seq 1 30); do
  if curl -sf "http://localhost:$PORT/metrics" > /dev/null; then
    echo ">> Nœud $N démarré ; métriques : http://localhost:$PORT/metrics"
    exit 0
  fi
  sleep 1
done
echo "!! L'exporteur du nœud $N ne répond pas : voir $KAFKA_APP_LOGS/node-$N/server.log"
exit 1
