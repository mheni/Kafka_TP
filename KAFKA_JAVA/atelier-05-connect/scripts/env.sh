#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# env.sh — Variables communes aux scripts de l'atelier 5 (chargé par "source").
# -----------------------------------------------------------------------------
export KAFKA_HOME="${KAFKA_HOME:-$HOME/kafka}"
export BS="${BS:-localhost:9092,localhost:9192,localhost:9292}"

# Version du connecteur Debezium pour PostgreSQL (compatible Kafka Connect 3.1 et plus)
export DEBEZIUM_VERSION="${DEBEZIUM_VERSION:-3.7.1.Final}"

# Dossier des plugins (connecteurs) de Kafka Connect
export PLUGINS_DIR="${PLUGINS_DIR:-$HOME/kafka-connect-plugins}"

# Adresse de l'API REST du worker Kafka Connect
export CONNECT_URL="${CONNECT_URL:-http://localhost:8083}"

# Journaux applicatifs du worker
export CONNECT_LOGS="${CONNECT_LOGS:-$HOME/kafka-logs/connect}"
