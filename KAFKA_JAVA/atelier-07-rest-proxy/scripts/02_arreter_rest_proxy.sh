#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 02_arreter_rest_proxy.sh — Arrête proprement REST Proxy.
# Attention : les instances de consumer de l'API v2 vivent dans la mémoire de
# REST Proxy ; elles disparaissent à l'arrêt (les offsets validés restent dans Kafka).
# -----------------------------------------------------------------------------
set -euo pipefail
PID="$(pgrep -f 'kafka-rest.properties' || true)"
if [ -z "$PID" ]; then echo "REST Proxy n'est pas démarré."; exit 0; fi
echo ">> Arrêt de REST Proxy (PID $PID)"
kill "$PID"
while kill -0 "$PID" 2>/dev/null; do sleep 1; done
echo ">> REST Proxy arrêté"
