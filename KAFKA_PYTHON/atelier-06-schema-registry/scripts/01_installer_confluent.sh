#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 01_installer_confluent.sh — Installe Confluent Platform Community dans
# $CONFLUENT_HOME. On n'en utilise que Schema Registry, REST Proxy (atelier 7)
# et les outils Avro : le cluster Kafka reste celui de l'atelier 1.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

if [ -x "$CONFLUENT_HOME/bin/schema-registry-start" ]; then
  echo ">> Confluent est déjà installé dans $CONFLUENT_HOME"
  exit 0
fi

SERIE="${CONFLUENT_VERSION%.*}"            # 8.4.0 -> 8.4
ARCHIVE="confluent-community-${CONFLUENT_VERSION}.tar.gz"
URL="https://packages.confluent.io/archive/${SERIE}/${ARCHIVE}"

echo ">> Téléchargement de $URL (environ 1 Go)"
wget -q --show-progress -O "/tmp/$ARCHIVE" "$URL"
echo ">> Extraction dans $CONFLUENT_HOME"
tar -xzf "/tmp/$ARCHIVE" -C /tmp
mv "/tmp/confluent-${CONFLUENT_VERSION}" "$CONFLUENT_HOME"
rm -f "/tmp/$ARCHIVE"
ls "$CONFLUENT_HOME"
