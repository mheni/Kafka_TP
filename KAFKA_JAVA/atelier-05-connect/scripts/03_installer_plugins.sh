#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 03_installer_plugins.sh — Installe les plugins de Kafka Connect :
#   - le connecteur Debezium pour PostgreSQL (téléchargé depuis Maven Central)
#   - les connecteurs "fichier" fournis avec Kafka (copiés depuis libs/)
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

mkdir -p "$PLUGINS_DIR"

ARCHIVE="debezium-connector-postgres-${DEBEZIUM_VERSION}-plugin.tar.gz"
URL="https://repo1.maven.org/maven2/io/debezium/debezium-connector-postgres/${DEBEZIUM_VERSION}/${ARCHIVE}"

if [ -d "$PLUGINS_DIR/debezium-connector-postgres" ]; then
  echo ">> Debezium est déjà installé dans $PLUGINS_DIR"
else
  echo ">> Téléchargement de Debezium $DEBEZIUM_VERSION"
  wget -q --show-progress -O "/tmp/$ARCHIVE" "$URL"
  tar -xzf "/tmp/$ARCHIVE" -C "$PLUGINS_DIR"
  rm -f "/tmp/$ARCHIVE"
fi

echo ">> Copie des connecteurs fichier fournis avec Kafka"
mkdir -p "$PLUGINS_DIR/connect-file"
cp "$KAFKA_HOME"/libs/connect-file-*.jar "$PLUGINS_DIR/connect-file/"

echo ">> Contenu de $PLUGINS_DIR :"
ls "$PLUGINS_DIR"
