#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# env.sh — Variables communes à tous les scripts de l'atelier 1.
# Ce fichier est "sourcé" (chargé) par les autres scripts : source env.sh
# Modifiez ici la version de Kafka ou les dossiers si besoin.
# -----------------------------------------------------------------------------

# Version de Kafka et de Scala (Kafka 4.x n'est publié que pour Scala 2.13)
export KAFKA_VERSION="${KAFKA_VERSION:-4.4.0}"
export SCALA_VERSION="2.13"

# Dossier d'installation de Kafka (les binaires)
export KAFKA_HOME="${KAFKA_HOME:-$HOME/kafka}"

# Dossier des données (les "logs" Kafka = les messages stockés sur disque)
export KAFKA_DATA="${KAFKA_DATA:-$HOME/kafka-data}"

# Dossier des journaux applicatifs (server.log, controller.log...) de chaque nœud
export KAFKA_APP_LOGS="${KAFKA_APP_LOGS:-$HOME/kafka-logs}"

# Mémoire donnée à chaque nœud (JVM). 512 Mo suffisent pour un TP ;
# Kafka prend 1 Go par défaut, soit 3 Go pour 3 nœuds.
export KAFKA_HEAP_OPTS="${KAFKA_HEAP_OPTS:--Xms512m -Xmx512m}"

# Ports : un port "client" (PLAINTEXT) et un port "contrôleur" par nœud
#   nœud 1 : 9092 / 9093   nœud 2 : 9192 / 9193   nœud 3 : 9292 / 9293
export BOOTSTRAP="localhost:9092,localhost:9192,localhost:9292"

# Fichier où l'on mémorise l'identifiant du cluster
export CLUSTER_ID_FILE="$KAFKA_DATA/cluster.id"
