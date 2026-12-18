#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 04_installer_convertisseur_avro.sh — Rend le convertisseur Avro de Confluent
# disponible pour Kafka Connect, en copiant les bibliothèques "serde tools"
# de Confluent dans le dossier des plugins. Redémarrez ensuite le worker.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

SOURCE="$CONFLUENT_HOME/share/java/kafka-serde-tools"
CIBLE="$PLUGINS_DIR/confluent-serde-tools"

if [ ! -d "$SOURCE" ]; then
  echo "!! Dossier introuvable : $SOURCE (Confluent est-il installé ?)"
  exit 1
fi
rm -rf "$CIBLE"
cp -R "$SOURCE" "$CIBLE"
echo ">> Convertisseurs copiés dans $CIBLE"
find "$CIBLE" -maxdepth 1 -iname "*avro*" -printf "  %f\n"
echo ">> Redémarrez maintenant Kafka Connect (scripts de l'atelier 5 : 05_arreter puis 04_demarrer)"
