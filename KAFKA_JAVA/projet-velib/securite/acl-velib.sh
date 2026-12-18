#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# acl-velib.sh — Jalon 7 (facultatif) : comptes et ACL du projet sur le cluster
# sécurisé de l'atelier 10. Un compte par application, droits minimaux.
# À lancer après 01_creer_topics.sh sur le cluster sécurisé :
#   export BS=localhost:9094,localhost:9194,localhost:9294
#   export KAFKA_COMMAND_CONFIG=~/kafka-securite/clients/admin.properties
# -----------------------------------------------------------------------------
set -euo pipefail
BS="${BS:-localhost:9094,localhost:9194,localhost:9294}"
ADMIN="${KAFKA_COMMAND_CONFIG:-$HOME/kafka-securite/clients/admin.properties}"
K="${KAFKA_HOME:-$HOME/kafka}/bin"

compte() {   # compte <utilisateur> <mot de passe>
  "$K/kafka-configs.sh" --bootstrap-server "$BS" --command-config "$ADMIN" --alter \
    --add-config "SCRAM-SHA-512=[iterations=8192,password=$2]" --entity-type users --entity-name "$1"
}
acl() {      # acl <arguments de kafka-acls.sh>
  "$K/kafka-acls.sh" --bootstrap-server "$BS" --command-config "$ADMIN" --add "$@" > /dev/null
}

echo ">> Comptes"
compte velib-collecteur  collecteur-secret
compte velib-moniteur    moniteur-secret
compte velib-alertes     alertes-secret
compte velib-indicateurs indicateurs-secret

echo ">> ACL du collecteur : écrire l'état des stations (JSON et Avro) et les erreurs"
for t in velib-stations velib-stations-avro velib-erreurs; do
  acl --allow-principal User:velib-collecteur --producer --topic "$t"
done

echo ">> ACL du moniteur : lire l'état, écrire les événements et les erreurs"
acl --allow-principal User:velib-moniteur --consumer --topic velib-stations --group velib-monitor-stations
acl --allow-principal User:velib-moniteur --producer --topic velib-stations-vides
acl --allow-principal User:velib-moniteur --producer --topic velib-erreurs

echo ">> ACL des alertes : lire les événements"
acl --allow-principal User:velib-alertes --consumer --topic velib-stations-vides --group velib-alertes

echo ">> ACL des indicateurs : lire l'état, écrire les indicateurs"
# Python : groupe velib-indicateurs ; Java (Kafka Streams) : groupe velib-indicateurs-streams,
# et ses topics internes, préfixés par l'application.id
acl --allow-principal User:velib-indicateurs --operation Read --operation Describe --topic velib-stations
acl --allow-principal User:velib-indicateurs --operation Read --group velib-indicateurs --resource-pattern-type prefixed
acl --allow-principal User:velib-indicateurs --producer --topic velib-indicateurs-villes
acl --allow-principal User:velib-indicateurs --operation All --topic velib-indicateurs-streams- \
    --resource-pattern-type prefixed
acl --allow-principal User:velib-indicateurs --operation Write --operation Describe \
    --transactional-id velib-indicateurs-streams --resource-pattern-type prefixed
acl --allow-principal User:velib-indicateurs --operation IdempotentWrite --cluster

"$K/kafka-acls.sh" --bootstrap-server "$BS" --command-config "$ADMIN" --list | grep -c 'User:velib-' \
  | xargs -I{} echo ">> {} ACL créées pour les comptes velib-*"
