#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 05_demarrer_prometheus.sh — Vérifie la configuration, puis démarre Prometheus
# en arrière-plan sur http://localhost:9090
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"
cd "$(dirname "$0")/.."

echo ">> Vérification de la configuration (promtool)"
"$PROMETHEUS_HOME/promtool" check config config/prometheus.yml

if pgrep -f "prometheus --config.file" > /dev/null; then
  echo ">> Prometheus tourne déjà : rechargement de la configuration"
  curl -s -X POST http://localhost:9090/-/reload
else
  mkdir -p "$PROMETHEUS_DATA" "$KAFKA_APP_LOGS/prometheus"
  nohup "$PROMETHEUS_HOME/prometheus" --config.file="$PWD/config/prometheus.yml" \
    --storage.tsdb.path="$PROMETHEUS_DATA" --web.enable-lifecycle \
    > "$KAFKA_APP_LOGS/prometheus/prometheus.log" 2>&1 &
  echo ">> Prometheus démarré (PID $!)"
fi

for _ in $(seq 1 30); do
  if curl -sf http://localhost:9090/-/ready > /dev/null; then
    echo ">> Prometheus est prêt : http://localhost:9090"; exit 0
  fi
  sleep 1
done
echo "!! Prometheus ne répond pas : voir $KAFKA_APP_LOGS/prometheus/prometheus.log"; exit 1
