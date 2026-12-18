#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 09_reinitialiser_cluster.sh — Arrête le cluster et EFFACE toutes ses données
# (messages, topics, identifiant). À utiliser pour repartir de zéro.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

read -r -p "Effacer toutes les données dans $KAFKA_DATA ? (oui/non) " REPONSE
if [ "$REPONSE" != "oui" ]; then echo "Annulé."; exit 0; fi

"$(dirname "$0")/08_arreter_cluster.sh"
rm -rf "$KAFKA_DATA" "$KAFKA_APP_LOGS"
echo ">> Données effacées. Relancez 04_formater_cluster.sh puis 05_demarrer_cluster.sh"
