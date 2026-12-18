#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# env.sh — Variables communes aux scripts du projet Vélib (chargé par "source").
# -----------------------------------------------------------------------------
export KAFKA_HOME="${KAFKA_HOME:-$HOME/kafka}"
export BS="${BS:-localhost:9092,localhost:9192,localhost:9292}"

# Pour le cluster sécurisé de l'atelier 10 (jalon 7) :
#   export BS=localhost:9094,localhost:9194,localhost:9294
#   export KAFKA_COMMAND_CONFIG=~/kafka-securite/clients/admin.properties
export KAFKA_COMMAND_CONFIG="${KAFKA_COMMAND_CONFIG:-}"

export DEBEZIUM_VERSION="${DEBEZIUM_VERSION:-3.7.1.Final}"
export PLUGINS_DIR="${PLUGINS_DIR:-$HOME/kafka-connect-plugins}"
export CONNECT_URL="${CONNECT_URL:-http://localhost:8083}"
export REGISTRY_URL="${REGISTRY_URL:-http://localhost:8081}"
export REST_URL="${REST_URL:-http://localhost:8082}"

# Dossier de l'atelier 9 (Prometheus, Grafana), dans le même sous-dépôt
export ATELIER9="${ATELIER9:-$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)/atelier-09-monitoring}"

# Options de connexion des outils natifs (vide pour le cluster de l'atelier 1)
# shellcheck disable=SC2034
OPTIONS_CONNEXION=()
# shellcheck disable=SC2034  # utilisé par les scripts qui chargent ce fichier
if [ -n "$KAFKA_COMMAND_CONFIG" ]; then OPTIONS_CONNEXION=(--command-config "$KAFKA_COMMAND_CONFIG"); fi
