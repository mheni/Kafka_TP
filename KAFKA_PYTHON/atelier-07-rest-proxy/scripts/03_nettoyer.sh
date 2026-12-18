#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 03_nettoyer.sh — Supprime les topics et groupes créés pendant l'atelier 7.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"
for t in commandes-rest velib-stations-rest; do
  "$KAFKA_HOME/bin/kafka-topics.sh" --bootstrap-server "$BS" --delete --topic "$t" 2>/dev/null \
    && echo ">> Topic $t supprimé" || echo "   (topic $t absent)"
done
for g in rest-groupe rest-groupe-partage rest-groupe-java rest-groupe-python; do
  "$KAFKA_HOME/bin/kafka-consumer-groups.sh" --bootstrap-server "$BS" --delete --group "$g" 2>/dev/null \
    && echo ">> Groupe $g supprimé" || echo "   (groupe $g absent ou encore actif)"
done
