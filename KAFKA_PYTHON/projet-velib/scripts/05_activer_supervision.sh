#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 05_activer_supervision.sh — Ajoute le projet Vélib à la supervision de l'atelier 9 :
#   - règles d'alerte Vélib dans Prometheus ;
#   - source de données PostgreSQL et tableau de bord Vélib dans Grafana.
# Prérequis : Prometheus et Grafana installés et démarrés (atelier 9).
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"
cd "$(dirname "$0")/.."

[ -f "$ATELIER9/config/prometheus.yml" ] || { echo "!! Atelier 9 introuvable : $ATELIER9"; exit 1; }

echo ">> Règles d'alerte Vélib -> $ATELIER9/config/"
cp monitoring/alertes-velib.yml "$ATELIER9/config/"
if ! grep -q 'alertes-velib.yml' "$ATELIER9/config/prometheus.yml"; then
  sed -i 's|^  - alertes.yml$|  - alertes.yml\n  - alertes-velib.yml|' "$ATELIER9/config/prometheus.yml"
fi
"$HOME/monitoring/prometheus/promtool" check config "$ATELIER9/config/prometheus.yml"
curl -s -X POST http://localhost:9090/-/reload && echo ">> Prometheus rechargé"

echo ">> Grafana : source PostgreSQL et tableau de bord"
sudo cp monitoring/datasource-velib-postgres.yml /etc/grafana/provisioning/datasources/velib-postgres.yml
sudo mkdir -p /var/lib/grafana/dashboards/kafka
sudo cp monitoring/velib-dashboard.json /var/lib/grafana/dashboards/kafka/
sudo chown -R grafana:grafana /var/lib/grafana/dashboards
sudo systemctl restart grafana-server
echo ">> Tableau de bord : http://localhost:3000 > Dashboards > Kafka - Formation > Vélib"
