#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 03_creer_base_velib.sh — Crée la base "velib", ses comptes et la table
# velib_etat dans le PostgreSQL de l'atelier 5.
# -----------------------------------------------------------------------------
set -euo pipefail
cd "$(dirname "$0")/.."
# shellcheck disable=SC2024  # voulu : c'est votre shell qui lit le fichier
sudo -u postgres psql -v ON_ERROR_STOP=1 < sql/velib.sql
echo ">> Base velib prête : psql \"host=localhost dbname=velib user=velib_lecteur password=lecteur_mdp\""
