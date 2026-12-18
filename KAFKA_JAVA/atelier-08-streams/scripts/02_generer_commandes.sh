#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 02_generer_commandes.sh — Envoie des commandes aléatoires dans commandes-flux.
#
#   ./scripts/02_generer_commandes.sh            une commande toutes les 0,5 s, sans fin
#   ./scripts/02_generer_commandes.sh 20         20 commandes puis s'arrête
#   ./scripts/02_generer_commandes.sh 0 0.1      sans fin, une commande toutes les 0,1 s
#
# Chaque message a pour clé le client et pour valeur une commande en JSON.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

NOMBRE="${1:-0}"   # 0 = sans fin (Ctrl+C pour arrêter)
PAUSE="${2:-0.5}"
CLIENTS=(alice bruno chloe dora emile)
PRODUITS=("Vélo de ville:349.90" "Casque:59.00" "Antivol:24.50" "Pompe:15.00" "Vélo électrique:1299.00")
DEBUT="$(date +%s)"

generer() {
  local i=1
  while [ "$NOMBRE" -eq 0 ] || [ "$i" -le "$NOMBRE" ]; do
    local client="${CLIENTS[RANDOM % ${#CLIENTS[@]}]}"
    local produit="${PRODUITS[RANDOM % ${#PRODUITS[@]}]}"
    # Identifiant unique : secondes depuis le lancement x 1000 + compteur
    printf '%s|{"id":%d,"client":"%s","produit":"%s","montant":%s}\n' \
      "$client" "$(( ($(date +%s) - DEBUT) * 1000 + i ))" "$client" "${produit%%:*}" "${produit##*:}"
    i=$((i + 1))
    sleep "$PAUSE"
  done
}

echo ">> Envoi de commandes dans $TOPIC_COMMANDES (Ctrl+C pour arrêter)" >&2
generer | tee /dev/stderr | "$KAFKA_HOME/bin/kafka-console-producer.sh" --bootstrap-server "$BS" \
  --topic "$TOPIC_COMMANDES" --reader-property parse.key=true --reader-property 'key.separator=|'
