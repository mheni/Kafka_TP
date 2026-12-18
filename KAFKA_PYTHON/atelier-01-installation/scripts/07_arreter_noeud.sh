#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 07_arreter_noeud.sh — Arrête UN SEUL nœud (par son PID).
# Attention : kafka-server-stop.sh arrête TOUS les nœuds Kafka de la machine,
# c'est pourquoi on cible ici le processus du nœud voulu.
# Usage : ./07_arreter_noeud.sh 3
# -----------------------------------------------------------------------------
set -euo pipefail

N="${1:?Usage : $0 <numéro du nœud : 1, 2 ou 3>}"
PID="$(pgrep -f "config/cluster/server-$N.properties" || true)"

if [ -z "$PID" ]; then
  echo "Le nœud $N n'est pas démarré."
  exit 0
fi

echo ">> Arrêt du nœud $N (PID $PID) : signal SIGTERM = arrêt propre"
kill "$PID"
while kill -0 "$PID" 2>/dev/null; do sleep 1; done
echo ">> Nœud $N arrêté"
