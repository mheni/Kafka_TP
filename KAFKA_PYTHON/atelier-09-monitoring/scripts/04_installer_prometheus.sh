#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 04_installer_prometheus.sh — Installe Prometheus (archive officielle, sans sudo).
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

if [ -x "$PROMETHEUS_HOME/prometheus" ]; then
  echo ">> Prometheus est déjà installé :"; "$PROMETHEUS_HOME/prometheus" --version | head -1; exit 0
fi
ARCHIVE="prometheus-$PROMETHEUS_VERSION.linux-amd64"
URL="https://github.com/prometheus/prometheus/releases/download/v$PROMETHEUS_VERSION/$ARCHIVE.tar.gz"
mkdir -p "$MONITORING_HOME"
echo ">> Téléchargement de $URL"
wget -q --show-progress -O "/tmp/$ARCHIVE.tar.gz" "$URL"
tar -xzf "/tmp/$ARCHIVE.tar.gz" -C /tmp
mv "/tmp/$ARCHIVE" "$PROMETHEUS_HOME"
rm "/tmp/$ARCHIVE.tar.gz"
"$PROMETHEUS_HOME/prometheus" --version | head -1
