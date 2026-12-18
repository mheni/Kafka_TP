#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 01_installer_postgresql.sh — Installe PostgreSQL et active la réplication
# logique (wal_level=logical), indispensable à la capture des changements.
# -----------------------------------------------------------------------------
set -euo pipefail

echo ">> Installation de PostgreSQL"
sudo apt update
sudo apt install -y postgresql postgresql-contrib

echo ">> Version installée"
sudo -u postgres psql -tc "SELECT version();"

echo ">> Activation de la réplication logique (wal_level=logical)"
sudo -u postgres psql -c "ALTER SYSTEM SET wal_level = logical;"

echo ">> Redémarrage de PostgreSQL pour appliquer le réglage"
sudo systemctl restart postgresql

echo ">> Vérification (doit afficher : logical)"
sudo -u postgres psql -tc "SHOW wal_level;"
