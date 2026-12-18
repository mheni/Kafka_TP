#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# produire_en_continu.sh — Envoie une commande toutes les demi-secondes dans le
# topic commandes-groupes, avec une clé client-1 à client-6.
# Usage : ./scripts/produire_en_continu.sh            (sans fin, Ctrl+C pour arrêter)
#         ./scripts/produire_en_continu.sh 20         (20 messages puis arrêt)
# -----------------------------------------------------------------------------
set -euo pipefail

BS="${BS:-localhost:9092,localhost:9192,localhost:9292}"
TOPIC="${TOPIC:-commandes-groupes}"
MAX="${1:-0}"            # 0 = sans fin

generer() {
  local i=1
  while [ "$MAX" -eq 0 ] || [ "$i" -le "$MAX" ]; do
    echo "client-$(( (i % 6) + 1 )):commande n°$i"
    i=$((i + 1))
    sleep 0.5
  done
}

echo ">> Envoi dans $TOPIC (Ctrl+C pour arrêter)" >&2
generer | kafka-console-producer.sh --bootstrap-server "$BS" --topic "$TOPIC" \
  --reader-property parse.key=true --reader-property key.separator=:
