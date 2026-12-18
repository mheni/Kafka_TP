#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 04_formater_cluster.sh — Génère UN identifiant de cluster et formate le
# stockage des 3 nœuds avec CE MÊME identifiant.
# À faire une seule fois, avant le tout premier démarrage.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

mkdir -p "$KAFKA_DATA"

if [ -f "$CLUSTER_ID_FILE" ]; then
  KAFKA_CLUSTER_ID="$(cat "$CLUSTER_ID_FILE")"
  echo ">> Identifiant de cluster existant réutilisé : $KAFKA_CLUSTER_ID"
else
  KAFKA_CLUSTER_ID="$("$KAFKA_HOME/bin/kafka-storage.sh" random-uuid)"
  echo "$KAFKA_CLUSTER_ID" > "$CLUSTER_ID_FILE"
  echo ">> Nouvel identifiant de cluster : $KAFKA_CLUSTER_ID"
fi

for N in 1 2 3; do
  echo ">> Formatage du nœud $N"
  "$KAFKA_HOME/bin/kafka-storage.sh" format \
    --cluster-id "$KAFKA_CLUSTER_ID" \
    --config "$KAFKA_HOME/config/cluster/server-$N.properties" \
    --ignore-formatted
done
