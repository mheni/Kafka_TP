#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# env.sh — Variables communes aux scripts de l'atelier 6 (chargé par "source").
# -----------------------------------------------------------------------------
export KAFKA_HOME="${KAFKA_HOME:-$HOME/kafka}"
export BS="${BS:-localhost:9092,localhost:9192,localhost:9292}"

# Confluent Platform, édition Community (Schema Registry, REST Proxy, outils Avro).
# La version 8.4 correspond à Apache Kafka 4.4.
export CONFLUENT_VERSION="${CONFLUENT_VERSION:-8.4.0}"
export CONFLUENT_HOME="${CONFLUENT_HOME:-$HOME/confluent}"

export REGISTRY_URL="${REGISTRY_URL:-http://localhost:8081}"
export REGISTRY_LOGS="${REGISTRY_LOGS:-$HOME/kafka-logs/schema-registry}"
export PLUGINS_DIR="${PLUGINS_DIR:-$HOME/kafka-connect-plugins}"
