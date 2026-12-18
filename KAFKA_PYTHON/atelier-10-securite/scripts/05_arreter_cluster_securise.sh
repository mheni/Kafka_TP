#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 05_arreter_cluster_securise.sh — Arrête les nœuds du cluster sécurisé (par PID),
# sans toucher au cluster de l'atelier 1.
# -----------------------------------------------------------------------------
set -euo pipefail
for N in 3 2 1; do
  PID="$(pgrep -f "server-securise-$N.properties" || true)"
  [ -z "$PID" ] && continue
  echo ">> Arrêt du nœud sécurisé $N (PID $PID)"
  kill "$PID"
  while kill -0 "$PID" 2>/dev/null; do sleep 1; done
done
echo ">> Cluster sécurisé arrêté"
