#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 05_arreter_connect.sh — Arrête proprement le worker Kafka Connect.
# Les connecteurs ne sont pas supprimés : ils redémarreront avec le worker.
# -----------------------------------------------------------------------------
set -euo pipefail
PID="$(pgrep -f 'connect-distributed.properties' || true)"
if [ -z "$PID" ]; then echo "Le worker n'est pas démarré."; exit 0; fi
echo ">> Arrêt du worker (PID $PID)"
kill "$PID"
while kill -0 "$PID" 2>/dev/null; do sleep 1; done
echo ">> Worker arrêté"
