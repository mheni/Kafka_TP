#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 01_installer_java.sh — Installe OpenJDK 17 (Kafka 4.x exige Java 17 pour les
# brokers ; les clients Java acceptent Java 11+).
# -----------------------------------------------------------------------------
set -euo pipefail

JAVA_VER="$(java -version 2>&1 || true)"
if grep -Eq 'version "(1[7-9]|2[0-9])' <<< "$JAVA_VER"; then
  echo "Java 17 ou plus est déjà installé :"
  java -version
  exit 0
fi

echo ">> Mise à jour de la liste des paquets"
sudo apt update
echo ">> Installation d'OpenJDK 17"
sudo apt install -y openjdk-17-jdk
echo ">> Vérification"
java -version
