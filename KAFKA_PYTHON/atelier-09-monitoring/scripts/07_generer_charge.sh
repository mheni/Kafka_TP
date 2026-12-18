#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 07_generer_charge.sh — Envoie un flux régulier de messages pour animer les
# tableaux de bord.
#   ./07_generer_charge.sh                200 messages/s pendant 10 minutes
#   ./07_generer_charge.sh 1000 120       1 000 messages/s pendant 2 minutes
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

DEBIT="${1:-200}"
DUREE="${2:-600}"
TOPIC=monitoring-demo

"$KAFKA_HOME/bin/kafka-topics.sh" --bootstrap-server "$BS" --create --if-not-exists \
  --topic "$TOPIC" --partitions 3 --replication-factor 3

echo ">> $DEBIT messages/s pendant $DUREE s dans $TOPIC (Ctrl+C pour arrêter)"
"$KAFKA_HOME/bin/kafka-producer-perf-test.sh" --topic "$TOPIC" \
  --num-records $((DEBIT * DUREE)) --throughput "$DEBIT" --record-size 200 \
  --command-property bootstrap.servers="$BS"
