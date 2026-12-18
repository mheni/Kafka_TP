#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 01_installer_jmx_exporter.sh — Télécharge l'exporteur JMX de Prometheus.
# C'est un "agent Java" : un .jar chargé au démarrage de la JVM de Kafka, qui
# publie les métriques JMX au format Prometheus.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

mkdir -p "$MONITORING_HOME"
if [ -f "$JMX_EXPORTER_JAR" ]; then
  echo ">> Déjà présent : $JMX_EXPORTER_JAR"
else
  URL="https://github.com/prometheus/jmx_exporter/releases/download/$JMX_EXPORTER_VERSION/jmx_prometheus_javaagent-$JMX_EXPORTER_VERSION.jar"
  echo ">> Téléchargement de $URL"
  wget -q --show-progress -O "$JMX_EXPORTER_JAR" "$URL"
fi
ls -l "$JMX_EXPORTER_JAR"
