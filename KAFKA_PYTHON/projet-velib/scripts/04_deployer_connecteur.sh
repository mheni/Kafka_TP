#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 04_deployer_connecteur.sh — Crée (ou met à jour) le connecteur velib-postgres.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"
cd "$(dirname "$0")/.."

NOM="$(jq -r .name connect/velib-postgres-sink.json)"
echo ">> Déploiement de $NOM"
# PUT /connectors/<nom>/config crée le connecteur s'il n'existe pas, sinon le met à jour
jq .config connect/velib-postgres-sink.json | curl -s -X PUT -H "Content-Type: application/json" \
  --data @- "$CONNECT_URL/connectors/$NOM/config" | jq '{name, type: .type, tasks: [.tasks[]?.task]}'
sleep 5
curl -s "$CONNECT_URL/connectors/$NOM/status" | jq '{connecteur: .connector.state, taches: [.tasks[].state]}'
