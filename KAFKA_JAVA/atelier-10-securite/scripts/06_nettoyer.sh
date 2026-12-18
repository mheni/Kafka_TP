#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 06_nettoyer.sh — Arrête le cluster sécurisé et supprime ses données, ses
# configurations et ses certificats.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"
"$(dirname "$0")/05_arreter_cluster_securise.sh"
rm -rf "$SECU_DATA" "$SECU_HOME" "$SECU_LOGS"
echo ">> Supprimés : $SECU_DATA, $SECU_HOME, $SECU_LOGS"
