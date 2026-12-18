#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 08_arreter_cluster.sh — Arrête proprement les 3 nœuds, l'un après l'autre.
# -----------------------------------------------------------------------------
set -euo pipefail
for N in 3 2 1; do
  "$(dirname "$0")/07_arreter_noeud.sh" "$N"
done
