#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 03_redemarrer_cluster_avec_exporter.sh — Redémarrage "roulant" (rolling restart)
# des 3 nœuds, un par un, pour charger l'exporteur JMX SANS interrompre le service.
#
# Pour chaque nœud : arrêt propre -> démarrage avec l'exporteur -> attente que
# toutes les partitions soient de nouveau complètement répliquées, avant de
# passer au nœud suivant. C'est la procédure utilisée en production pour
# changer une configuration ou mettre Kafka à jour.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"
DIR="$(dirname "$0")"

sous_repliquees() {
  "$KAFKA_HOME/bin/kafka-topics.sh" --bootstrap-server "$BS" --describe \
    --under-replicated-partitions 2>/dev/null | grep -c 'Topic:' || true
}

for N in 1 2 3; do
  echo "================ Nœud $N ================"
  PID="$(pgrep -f "config/cluster/server-$N.properties" || true)"
  if [ -n "$PID" ]; then
    echo ">> Arrêt propre du nœud $N (PID $PID)"
    kill "$PID"
    while kill -0 "$PID" 2>/dev/null; do sleep 1; done
  fi
  "$DIR/02_demarrer_noeud_avec_exporter.sh" "$N"

  echo ">> Attente de la resynchronisation des réplicas (jusqu'à 120 s)..."
  for _ in $(seq 1 60); do
    NB="$(sous_repliquees)"
    if [ "$NB" -eq 0 ]; then echo ">> Toutes les partitions sont répliquées"; break; fi
    echo "   $NB partition(s) encore sous-répliquée(s)"
    sleep 2
  done
done
echo ">> Les 3 nœuds publient leurs métriques sur les ports 7071, 7072 et 7073"
