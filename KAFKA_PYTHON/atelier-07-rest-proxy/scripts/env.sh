#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# env.sh — Variables communes aux scripts de l'atelier 7 (chargé par "source").
# -----------------------------------------------------------------------------
export KAFKA_HOME="${KAFKA_HOME:-$HOME/kafka}"
export BS="${BS:-localhost:9092,localhost:9192,localhost:9292}"

# Confluent Platform Community, installé à l'atelier 6 (scripts/01_installer_confluent.sh).
export CONFLUENT_HOME="${CONFLUENT_HOME:-$HOME/confluent}"

export REGISTRY_URL="${REGISTRY_URL:-http://localhost:8081}"
export REST_URL="${REST_URL:-http://localhost:8082}"
export REST_LOGS="${REST_LOGS:-$HOME/kafka-logs/rest-proxy}"
