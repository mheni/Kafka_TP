#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 02_installer_kafka.sh — Télécharge Kafka, l'installe dans $KAFKA_HOME et
# ajoute ses commandes au PATH.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

ARCHIVE="kafka_${SCALA_VERSION}-${KAFKA_VERSION}.tgz"
URL="https://archive.apache.org/dist/kafka/${KAFKA_VERSION}/${ARCHIVE}"

if [ -x "$KAFKA_HOME/bin/kafka-server-start.sh" ]; then
  echo "Kafka est déjà installé dans $KAFKA_HOME"
  exit 0
fi

echo ">> Téléchargement de $URL"
cd /tmp
wget -q --show-progress -O "$ARCHIVE" "$URL"

echo ">> Extraction et installation dans $KAFKA_HOME"
tar -xzf "$ARCHIVE"
mv "kafka_${SCALA_VERSION}-${KAFKA_VERSION}" "$KAFKA_HOME"
rm -f "$ARCHIVE"

# Ajout au PATH (une seule fois) pour taper kafka-topics.sh sans chemin
if ! grep -q 'KAFKA_HOME' "$HOME/.bashrc"; then
  {
    echo ''
    echo '# Apache Kafka (atelier 1)'
    echo "export KAFKA_HOME=$KAFKA_HOME"
    echo 'export PATH="$KAFKA_HOME/bin:$PATH"'
  } >> "$HOME/.bashrc"
  echo ">> PATH mis à jour dans ~/.bashrc (ouvrez un nouveau terminal ou tapez : source ~/.bashrc)"
fi

echo ">> Version installée :"
"$KAFKA_HOME/bin/kafka-topics.sh" --version
