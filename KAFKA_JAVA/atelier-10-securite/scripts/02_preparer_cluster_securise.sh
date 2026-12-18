#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 02_preparer_cluster_securise.sh — Génère, à partir des modèles du dossier config/ :
#   ~/kafka-securite/config/server-securise-{1,2,3}.properties   (les 3 nœuds)
#   ~/kafka-securite/clients/{admin,alice,bruno,mauvais-mdp}.properties  (les clients)
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"
cd "$(dirname "$0")/.."

[ -f "$SECU_CERTS/noeud.keystore.p12" ] || { echo "!! Lancez d'abord 01_creer_certificats.sh"; exit 1; }
mkdir -p "$SECU_CONFIG" "$SECU_CLIENTS"

for N in 1 2 3; do
  PREFIXE=$((9 * 1000 + (N - 1) * 100))    # 9000, 9100, 9200
  sed -e "s|__N__|$N|g" \
      -e "s|__PORT_CLIENT__|$((PREFIXE + 94))|g" \
      -e "s|__PORT_CONTROLEUR__|$((PREFIXE + 95))|g" \
      -e "s|__DATA__|$SECU_DATA|g" \
      -e "s|__CERTS__|$SECU_CERTS|g" \
      -e "s|__MDP_MAGASINS__|$MDP_MAGASINS|g" \
      -e "s|__ADMIN_MDP__|$ADMIN_MDP|g" \
      -e "s|__CONTROLEUR_MDP__|$CONTROLEUR_MDP|g" \
      config/server-securise.properties.modele > "$SECU_CONFIG/server-securise-$N.properties"
  echo ">> $SECU_CONFIG/server-securise-$N.properties (ports $((PREFIXE + 94)) / $((PREFIXE + 95)))"
done

client() {  # client <fichier> <utilisateur> <mot de passe>
  sed -e "s|__UTILISATEUR__|$2|g" -e "s|__MDP__|$3|g" \
      -e "s|__CERTS__|$SECU_CERTS|g" -e "s|__MDP_MAGASINS__|$MDP_MAGASINS|g" \
      config/client.properties.modele > "$SECU_CLIENTS/$1.properties"
  chmod 600 "$SECU_CLIENTS/$1.properties"
  echo ">> $SECU_CLIENTS/$1.properties"
}
client admin       admin "$ADMIN_MDP"
client alice       alice alice-secret
client bruno       bruno bruno-secret
client mauvais-mdp alice pas-le-bon-mot-de-passe
