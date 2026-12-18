#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 01_creer_topics.sh — Crée les topics du projet Vélib.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

creer() {  # creer <topic> <partitions> [--config ...]
  local topic="$1" partitions="$2"; shift 2
  "$KAFKA_HOME/bin/kafka-topics.sh" --bootstrap-server "$BS" "${OPTIONS_CONNEXION[@]}" \
    --create --if-not-exists --topic "$topic" --partitions "$partitions" --replication-factor 3 \
    --config min.insync.replicas=2 "$@"
  echo ">> $topic ($partitions partitions)"
}

# État des stations : 10 partitions comme dans le TP ; l'état est vite périmé,
# on garde 1 heure (segments de 10 min pour que la suppression soit effective).
creer velib-stations 10 --config retention.ms=3600000 --config segment.ms=600000
creer velib-stations-avro 10 --config retention.ms=3600000 --config segment.ms=600000
# Événements "station vide" / "de nouveau disponible" : 7 jours
creer velib-stations-vides 3 --config retention.ms=604800000
# Indicateurs par ville : seule la dernière valeur de chaque ville compte
creer velib-indicateurs-villes 3 --config cleanup.policy=compact
# Messages invalides, à analyser : 7 jours
creer velib-erreurs 1 --config retention.ms=604800000

"$KAFKA_HOME/bin/kafka-topics.sh" --bootstrap-server "$BS" "${OPTIONS_CONNEXION[@]}" --list | grep '^velib-'
