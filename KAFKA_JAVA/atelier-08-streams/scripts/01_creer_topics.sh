#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 01_creer_topics.sh — Crée les topics de la partie B de l'atelier 8.
# Les topics d'entrée et de sortie ont tous 3 partitions : une même clé (le
# client) tombe ainsi dans la même partition en entrée et en sortie.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

creer() {  # creer <topic> [options supplémentaires]
  local topic="$1"; shift
  "$KAFKA_HOME/bin/kafka-topics.sh" --bootstrap-server "$BS" --create --if-not-exists \
    --topic "$topic" --partitions 3 --replication-factor 3 --config min.insync.replicas=2 "$@"
  echo ">> $topic"
}

# Entrée commune
creer "$TOPIC_COMMANDES"

# Sorties de la version Java (Kafka Streams)
creer commandes-importantes
creer commandes-par-client --config cleanup.policy=compact
creer total-par-client     --config cleanup.policy=compact
creer commandes-par-minute

# Sorties de la version Python (consume-transform-produce)
creer commandes-importantes-python
creer stats-clients-python --config cleanup.policy=compact
creer commandes-importantes-eos
