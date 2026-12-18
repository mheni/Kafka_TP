#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 02_creer_base.sh — Crée les utilisateurs, la base "boutique", la table et la
# publication, en exécutant sql/01_creer_base.sql en tant que superutilisateur.
# Le fichier est lu par votre shell puis transmis à psql (sudo -u postgres n'a
# pas toujours le droit de lire votre dossier personnel).
# -----------------------------------------------------------------------------
set -euo pipefail
cd "$(dirname "$0")/.."
# shellcheck disable=SC2024  # voulu : c'est votre shell qui lit le fichier
sudo -u postgres psql -v ON_ERROR_STOP=1 < sql/01_creer_base.sql
