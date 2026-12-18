#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 02_demarrer_schema_registry.sh — Démarre Schema Registry en arrière-plan et
# attend que son API REST réponde.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"
cd "$(dirname "$0")/.."

if pgrep -f 'schema-registry.properties' > /dev/null; then
  echo ">> Schema Registry tourne déjà"
else
  mkdir -p "$REGISTRY_LOGS"
  echo ">> Démarrage de Schema Registry"
  LOG_DIR="$REGISTRY_LOGS" "$CONFLUENT_HOME/bin/schema-registry-start" -daemon \
    "$PWD/config/schema-registry.properties"
fi

echo ">> Attente de l'API REST sur $REGISTRY_URL (jusqu'à 60 s)..."
for _ in $(seq 1 60); do
  if curl -sf "$REGISTRY_URL/subjects" > /dev/null; then
    echo ">> Schema Registry est prêt. Sujets enregistrés :"
    curl -s "$REGISTRY_URL/subjects"; echo
    exit 0
  fi
  sleep 1
done
echo "!! Schema Registry ne répond pas : consultez les journaux dans $REGISTRY_LOGS"
exit 1
