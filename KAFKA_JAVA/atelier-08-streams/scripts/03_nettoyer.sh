#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 03_nettoyer.sh — Supprime les topics, groupes et états locaux de l'atelier 8.
# À lancer quand toutes les applications de l'atelier sont arrêtées.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

for t in "$TOPIC_COMMANDES" commandes-importantes commandes-par-client total-par-client \
         commandes-par-minute commandes-importantes-python stats-clients-python \
         commandes-importantes-eos streams-plaintext-input streams-wordcount-output; do
  "$KAFKA_HOME/bin/kafka-topics.sh" --bootstrap-server "$BS" --delete --if-exists --topic "$t"
done

# Topics internes des applications Kafka Streams (repartition, changelog)
"$KAFKA_HOME/bin/kafka-topics.sh" --bootstrap-server "$BS" --list \
  | grep -E '^(streams-wordcount|filtre-commandes|statistiques-clients|commandes-par-minute-app)-' \
  | while read -r t; do
      "$KAFKA_HOME/bin/kafka-topics.sh" --bootstrap-server "$BS" --delete --topic "$t"
    done

for g in streams-wordcount filtre-commandes statistiques-clients commandes-par-minute-app \
         filtre-python compteur-python eos-python; do
  "$KAFKA_HOME/bin/kafka-consumer-groups.sh" --bootstrap-server "$BS" --delete --group "$g" \
    2>/dev/null || true
done

# État local de Kafka Streams (répertoire state.dir par défaut)
rm -rf /tmp/kafka-streams
echo ">> Atelier 8 nettoyé"
