#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 06_nettoyer.sh — Supprime les connecteurs de l'atelier et le slot de
# réplication PostgreSQL. IMPORTANT : un slot abandonné empêche PostgreSQL de
# libérer son journal (WAL), qui grossit jusqu'à remplir le disque.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

for c in fichier-source postgres-cdc archive-commandes archive-avec-dlq; do
  curl -s -o /dev/null -X DELETE "$CONNECT_URL/connectors/$c" && echo ">> Connecteur $c supprimé (s'il existait)"
done

echo ">> Suppression du slot de réplication debezium_boutique"
sudo -u postgres psql -d boutique -c \
  "SELECT pg_drop_replication_slot(slot_name) FROM pg_replication_slots WHERE slot_name = 'debezium_boutique';"
