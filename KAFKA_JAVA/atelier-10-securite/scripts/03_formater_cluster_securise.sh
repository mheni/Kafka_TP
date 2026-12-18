#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 03_formater_cluster_securise.sh — Formate les 3 nœuds du cluster sécurisé.
#
# --add-scram crée le compte SCRAM "admin" DÈS le formatage : les nœuds en ont
# besoin pour s'authentifier entre eux au tout premier démarrage.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

if [ -d "$SECU_DATA/node-1" ]; then
  echo "!! $SECU_DATA existe déjà : cluster déjà formaté (06_nettoyer.sh pour repartir de zéro)"
  exit 1
fi
CLUSTER_ID="$("$KAFKA_HOME/bin/kafka-storage.sh" random-uuid)"
echo ">> Identifiant du cluster sécurisé : $CLUSTER_ID"
for N in 1 2 3; do
  "$KAFKA_HOME/bin/kafka-storage.sh" format -t "$CLUSTER_ID" \
    -c "$SECU_CONFIG/server-securise-$N.properties" \
    --add-scram "SCRAM-SHA-512=[name=admin,password=$ADMIN_MDP]"
done
