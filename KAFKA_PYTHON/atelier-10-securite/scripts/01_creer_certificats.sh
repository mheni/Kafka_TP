#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 01_creer_certificats.sh — Crée une autorité de certification (CA) de formation,
# puis le certificat des nœuds, signé par cette CA.
#
# Fichiers produits dans ~/kafka-securite/certs :
#   ca.key / ca.crt          la CA : clé privée (à protéger !) et certificat public
#   noeud.keystore.p12       magasin de clés des nœuds : clé privée + certificat signé
#   truststore.p12           magasin de confiance : le certificat de la CA (clients Java, nœuds)
#   ca.crt                   le même certificat de CA, au format PEM (clients Python)
#
# Un seul certificat sert aux 3 nœuds : ils tournent tous sur "localhost".
# En production, chaque nœud a son propre certificat, à son nom de machine.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

mkdir -p "$SECU_CERTS"
cd "$SECU_CERTS"
if [ -f noeud.keystore.p12 ]; then
  echo ">> Les certificats existent déjà dans $SECU_CERTS (supprimez le dossier pour les recréer)"
  exit 0
fi
SAN="DNS:localhost,IP:127.0.0.1"

echo ">> 1. Autorité de certification (CA), valable 1 an"
openssl req -new -x509 -days 365 -nodes -newkey rsa:2048 \
  -keyout ca.key -out ca.crt -subj "/CN=CA Formation Kafka/O=Formation"

echo ">> 2. Paire de clés des nœuds, dans un magasin de clés PKCS12"
keytool -genkeypair -alias noeud -keyalg RSA -keysize 2048 -validity 365 \
  -keystore noeud.keystore.p12 -storetype PKCS12 -storepass "$MDP_MAGASINS" \
  -dname "CN=localhost,O=Formation" -ext "SAN=$SAN"

echo ">> 3. Demande de signature (CSR)"
keytool -certreq -alias noeud -keystore noeud.keystore.p12 -storepass "$MDP_MAGASINS" \
  -file noeud.csr -ext "SAN=$SAN"

echo ">> 4. Signature par la CA"
printf 'subjectAltName=%s\n' "$SAN" > san.ext
openssl x509 -req -in noeud.csr -CA ca.crt -CAkey ca.key -CAcreateserial \
  -out noeud.crt -days 365 -sha256 -extfile san.ext

echo ">> 5. Import de la CA puis du certificat signé dans le magasin de clés"
keytool -importcert -alias ca -file ca.crt -keystore noeud.keystore.p12 \
  -storepass "$MDP_MAGASINS" -noprompt
keytool -importcert -alias noeud -file noeud.crt -keystore noeud.keystore.p12 \
  -storepass "$MDP_MAGASINS" -noprompt

echo ">> 6. Magasin de confiance : le certificat de la CA"
keytool -importcert -alias ca -file ca.crt -keystore truststore.p12 -storetype PKCS12 \
  -storepass "$MDP_MAGASINS" -noprompt

rm -f noeud.csr san.ext ca.srl
chmod 600 ca.key noeud.keystore.p12
echo ">> Vérification de la chaîne de confiance :"
openssl verify -CAfile ca.crt noeud.crt
ls -l "$SECU_CERTS"
