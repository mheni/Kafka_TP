#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# env.sh — Variables communes aux scripts de l'atelier 9 (chargé par "source").
# -----------------------------------------------------------------------------
export KAFKA_HOME="${KAFKA_HOME:-$HOME/kafka}"
export KAFKA_APP_LOGS="${KAFKA_APP_LOGS:-$HOME/kafka-logs}"
export KAFKA_HEAP_OPTS="${KAFKA_HEAP_OPTS:--Xms512m -Xmx512m}"
export BS="${BS:-localhost:9092,localhost:9192,localhost:9292}"

# Dossier des outils de supervision
export MONITORING_HOME="${MONITORING_HOME:-$HOME/monitoring}"

# Exporteur JMX de Prometheus (agent Java chargé dans chaque nœud Kafka)
export JMX_EXPORTER_VERSION="${JMX_EXPORTER_VERSION:-1.7.0}"
export JMX_EXPORTER_JAR="$MONITORING_HOME/jmx_prometheus_javaagent-$JMX_EXPORTER_VERSION.jar"
# Port de l'exporteur du nœud N : 7070 + N (7071, 7072, 7073)
export JMX_EXPORTER_PORT_BASE=7070

# Prometheus (version LTS)
export PROMETHEUS_VERSION="${PROMETHEUS_VERSION:-3.13.5}"
export PROMETHEUS_HOME="$MONITORING_HOME/prometheus"
export PROMETHEUS_DATA="$MONITORING_HOME/prometheus-data"
