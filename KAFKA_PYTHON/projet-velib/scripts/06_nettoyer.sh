#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 06_nettoyer.sh — Supprime le connecteur, les topics, les groupes et la base du projet.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

curl -s -X DELETE "$CONNECT_URL/connectors/velib-postgres" > /dev/null || true
for t in velib-stations velib-stations-avro velib-stations-vides velib-indicateurs-villes velib-erreurs; do
  "$KAFKA_HOME/bin/kafka-topics.sh" --bootstrap-server "$BS" "${OPTIONS_CONNEXION[@]}" --delete --if-exists --topic "$t"
done
"$KAFKA_HOME/bin/kafka-topics.sh" --bootstrap-server "$BS" "${OPTIONS_CONNEXION[@]}" --list \
  | grep '^velib-indicateurs-streams-' | while read -r t; do
      "$KAFKA_HOME/bin/kafka-topics.sh" --bootstrap-server "$BS" "${OPTIONS_CONNEXION[@]}" --delete --topic "$t"
    done
for g in velib-monitor-stations velib-alertes velib-indicateurs velib-indicateurs-streams connect-velib-postgres; do
  "$KAFKA_HOME/bin/kafka-consumer-groups.sh" --bootstrap-server "$BS" "${OPTIONS_CONNEXION[@]}" \
    --delete --group "$g" 2>/dev/null || true
done
curl -s -X DELETE "$REGISTRY_URL/subjects/velib-stations-avro-value" > /dev/null || true
sudo -u postgres psql -c "DROP DATABASE IF EXISTS velib;" -c "DROP ROLE IF EXISTS velib_app;" \
  -c "DROP ROLE IF EXISTS velib_lecteur;" || true
rm -rf /tmp/kafka-streams/velib-indicateurs-streams
echo ">> Projet Vélib nettoyé"
