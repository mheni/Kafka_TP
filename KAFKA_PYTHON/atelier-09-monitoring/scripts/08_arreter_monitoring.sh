#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 08_arreter_monitoring.sh — Arrête Prometheus et Grafana.
# Les nœuds Kafka continuent de tourner (avec leur exporteur JMX). Pour les
# redémarrer sans exporteur : scripts de l'atelier 1 (07_arreter_noeud.sh, 05_demarrer_cluster.sh).
# -----------------------------------------------------------------------------
set -euo pipefail
PID="$(pgrep -f "prometheus --config.file" || true)"
if [ -n "$PID" ]; then
  echo ">> Arrêt de Prometheus (PID $PID)"; kill "$PID"
fi
if systemctl is-active --quiet grafana-server 2>/dev/null; then
  echo ">> Arrêt de Grafana"; sudo systemctl stop grafana-server
fi
echo ">> Supervision arrêtée"
