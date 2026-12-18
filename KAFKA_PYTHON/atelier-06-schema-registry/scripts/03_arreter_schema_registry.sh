#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 03_arreter_schema_registry.sh — Arrête proprement Schema Registry.
# Les schémas ne sont pas perdus : ils sont stockés dans le topic _schemas.
# -----------------------------------------------------------------------------
set -euo pipefail
PID="$(pgrep -f 'schema-registry.properties' || true)"
if [ -z "$PID" ]; then echo "Schema Registry n'est pas démarré."; exit 0; fi
echo ">> Arrêt de Schema Registry (PID $PID)"
kill "$PID"
while kill -0 "$PID" 2>/dev/null; do sleep 1; done
echo ">> Schema Registry arrêté"
