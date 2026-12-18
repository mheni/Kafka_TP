#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 02_installer_jdbc_sink.sh — Installe le connecteur Debezium JDBC (sink) :
# il écrit le contenu d'un topic dans une table de base de données.
# Prérequis : atelier 5 (worker Kafka Connect) et atelier 6, étape 8
# (convertisseur Avro installé dans le même dossier de plugins).
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

ARCHIVE="debezium-connector-jdbc-${DEBEZIUM_VERSION}-plugin.tar.gz"
URL="https://repo1.maven.org/maven2/io/debezium/debezium-connector-jdbc/${DEBEZIUM_VERSION}/${ARCHIVE}"
mkdir -p "$PLUGINS_DIR"
if [ -d "$PLUGINS_DIR/debezium-connector-jdbc" ]; then
  echo ">> Le connecteur JDBC est déjà installé"
else
  echo ">> Téléchargement de $URL"
  wget -q --show-progress -O "/tmp/$ARCHIVE" "$URL"
  tar -xzf "/tmp/$ARCHIVE" -C "$PLUGINS_DIR"
  rm -f "/tmp/$ARCHIVE"
fi
[ -d "$PLUGINS_DIR/confluent-serde-tools" ] || \
  echo "!! Convertisseur Avro absent : lancez ../atelier-06-schema-registry/scripts/04_installer_convertisseur_avro.sh"
ls "$PLUGINS_DIR"
echo ">> Redémarrez le worker Kafka Connect pour charger le nouveau plugin (scripts de l'atelier 5)"
