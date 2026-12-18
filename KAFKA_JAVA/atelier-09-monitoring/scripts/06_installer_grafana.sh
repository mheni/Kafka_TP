#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 06_installer_grafana.sh — Installe Grafana depuis le dépôt APT officiel, puis
# le configure automatiquement ("provisioning") : source de données Prometheus
# et tableau de bord Kafka de l'atelier.
# Nécessite sudo. Grafana : http://localhost:3000 (admin / admin au premier accès)
# -----------------------------------------------------------------------------
set -euo pipefail
cd "$(dirname "$0")/.."

if ! command -v grafana > /dev/null && ! [ -x /usr/sbin/grafana-server ]; then
  echo ">> Ajout du dépôt APT de Grafana"
  sudo apt-get install -y apt-transport-https wget gnupg
  sudo mkdir -p /etc/apt/keyrings
  wget -q -O - https://apt.grafana.com/gpg.key | gpg --dearmor | sudo tee /etc/apt/keyrings/grafana.gpg > /dev/null
  echo "deb [signed-by=/etc/apt/keyrings/grafana.gpg] https://apt.grafana.com stable main" \
    | sudo tee /etc/apt/sources.list.d/grafana.list > /dev/null
  sudo apt-get update
  sudo apt-get install -y grafana
fi

echo ">> Configuration automatique (provisioning)"
sudo cp grafana/provisioning/datasources/prometheus.yml /etc/grafana/provisioning/datasources/kafka-formation.yml
sudo cp grafana/provisioning/dashboards/kafka.yml /etc/grafana/provisioning/dashboards/kafka-formation.yml
sudo mkdir -p /var/lib/grafana/dashboards/kafka
sudo cp grafana/dashboards/*.json /var/lib/grafana/dashboards/kafka/
sudo chown -R grafana:grafana /var/lib/grafana/dashboards

echo ">> Démarrage de Grafana"
sudo systemctl enable grafana-server
sudo systemctl restart grafana-server
for _ in $(seq 1 60); do
  if curl -sf http://localhost:3000/api/health > /dev/null; then
    echo ">> Grafana est prêt : http://localhost:3000 (admin / admin)"; exit 0
  fi
  sleep 1
done
echo "!! Grafana ne répond pas : sudo journalctl -u grafana-server"; exit 1
