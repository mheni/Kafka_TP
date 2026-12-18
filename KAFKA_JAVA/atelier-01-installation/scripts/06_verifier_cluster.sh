#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 06_verifier_cluster.sh — Affiche l'état du cluster : processus, ports,
# identifiant, quorum KRaft.
# -----------------------------------------------------------------------------
set -uo pipefail
source "$(dirname "$0")/env.sh"

echo "=== Processus Kafka en cours ==="
for N in 1 2 3; do
  PID="$(pgrep -f "config/cluster/server-$N.properties" || true)"
  if [ -n "$PID" ]; then echo "nœud $N : en marche (PID $PID)"; else echo "nœud $N : ARRÊTÉ"; fi
done

echo
echo "=== Ports en écoute (9x92 = clients, 9x93 = contrôleurs) ==="
ss -ltn | grep -E ':9(0|1|2)9(2|3) ' || echo "aucun port Kafka en écoute"

echo
echo "=== Identifiant du cluster ==="
"$KAFKA_HOME/bin/kafka-cluster.sh" cluster-id --bootstrap-server "$BOOTSTRAP"

echo
echo "=== État du quorum KRaft ==="
"$KAFKA_HOME/bin/kafka-metadata-quorum.sh" --bootstrap-server "$BOOTSTRAP" describe --status

echo
echo "=== Réplication du journal de métadonnées ==="
"$KAFKA_HOME/bin/kafka-metadata-quorum.sh" --bootstrap-server "$BOOTSTRAP" describe --replication
