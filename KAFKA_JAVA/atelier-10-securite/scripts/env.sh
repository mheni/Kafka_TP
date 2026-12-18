#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# env.sh — Variables communes aux scripts de l'atelier 10 (chargé par "source").
#
# ATTENTION : les mots de passe sont écrits ici pour simplifier la formation.
# En production, ils ne sont jamais dans un dépôt Git : on utilise un coffre-fort
# de secrets (Vault, gestionnaire de secrets du cloud...) ou des variables
# d'environnement injectées au déploiement.
# -----------------------------------------------------------------------------
export KAFKA_HOME="${KAFKA_HOME:-$HOME/kafka}"
export KAFKA_HEAP_OPTS="${KAFKA_HEAP_OPTS:--Xms512m -Xmx512m}"

# Le cluster sécurisé est un NOUVEAU cluster, séparé de celui de l'atelier 1
export SECU_HOME="${SECU_HOME:-$HOME/kafka-securite}"   # certificats, configurations
export SECU_CERTS="$SECU_HOME/certs"
export SECU_CONFIG="$SECU_HOME/config"                   # server-securise-N.properties
export SECU_CLIENTS="$SECU_HOME/clients"                 # fichiers de connexion des clients
export SECU_DATA="${SECU_DATA:-$HOME/kafka-data-securise}"
export SECU_LOGS="${SECU_LOGS:-$HOME/kafka-logs/securise}"

# Ports du nœud N : client SASL_SSL 9N94, contrôleur 9N95 (nœud 1 : 9094 / 9095)
export BS_SECU="localhost:9094,localhost:9194,localhost:9294"

# Mot de passe des magasins de clés et de confiance (keystore, truststore)
export MDP_MAGASINS="${MDP_MAGASINS:-formation-ssl}"

# Comptes
export ADMIN_MDP="${ADMIN_MDP:-admin-secret}"            # super-utilisateur, SCRAM
export CONTROLEUR_MDP="${CONTROLEUR_MDP:-controleur-secret}"  # liaison entre contrôleurs, PLAIN
