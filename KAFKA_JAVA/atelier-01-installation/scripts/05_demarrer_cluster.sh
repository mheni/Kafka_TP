#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 05_demarrer_cluster.sh — Démarre les 3 nœuds en arrière-plan (-daemon).
# Chaque nœud écrit ses journaux dans son propre dossier (LOG_DIR), sinon les
# 3 nœuds écriraient dans le même fichier logs/server.log.
# Usage : ./05_demarrer_cluster.sh        (les 3 nœuds)
#         ./05_demarrer_cluster.sh 2      (seulement le nœud 2)
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

NODES="${1:-1 2 3}"
for N in $NODES; do
  if pgrep -f "config/cluster/server-$N.properties" > /dev/null; then
    echo ">> Le nœud $N tourne déjà"
    continue
  fi
  mkdir -p "$KAFKA_APP_LOGS/node-$N"
  echo ">> Démarrage du nœud $N"
  LOG_DIR="$KAFKA_APP_LOGS/node-$N" \
    "$KAFKA_HOME/bin/kafka-server-start.sh" -daemon \
    "$KAFKA_HOME/config/cluster/server-$N.properties"
done

echo ">> Attente de 10 secondes le temps que le quorum s'établisse..."
sleep 10
"$(dirname "$0")/06_verifier_cluster.sh"
