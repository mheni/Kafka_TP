#!/usr/bin/env bash
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
# -----------------------------------------------------------------------------
# 03_preparer_cluster.sh — Génère les 3 fichiers de configuration du cluster
# (un par nœud) dans $KAFKA_HOME/config/cluster/.
# Les 3 nœuds tournent sur la même machine : ils diffèrent par node.id,
# leurs ports et leur dossier de données.
# -----------------------------------------------------------------------------
set -euo pipefail
source "$(dirname "$0")/env.sh"

CONF_DIR="$KAFKA_HOME/config/cluster"
mkdir -p "$CONF_DIR"

for N in 1 2 3; do
  # nœud 1 -> 9092/9093, nœud 2 -> 9192/9193, nœud 3 -> 9292/9293
  CLIENT_PORT="9$((N - 1))92"
  CTRL_PORT="9$((N - 1))93"

  cat > "$CONF_DIR/server-$N.properties" <<CONF
# ===================== Nœud $N sur 3 (broker + contrôleur) =====================

# Rôles du nœud : il stocke les données (broker) ET gère les métadonnées
# (controller). Ce mode "combiné" convient aux TP ; en production on sépare.
process.roles=broker,controller

# Identifiant unique du nœud dans le cluster
node.id=$N

# Les 3 contrôleurs qui votent (quorum KRaft) : id@hôte:port_contrôleur
controller.quorum.voters=1@localhost:9093,2@localhost:9193,3@localhost:9293

# Ports d'écoute : PLAINTEXT pour les clients et les autres brokers,
# CONTROLLER pour le dialogue entre contrôleurs
listeners=PLAINTEXT://:$CLIENT_PORT,CONTROLLER://:$CTRL_PORT

# Adresses annoncées aux clients (ce qu'ils utiliseront pour se reconnecter)
advertised.listeners=PLAINTEXT://localhost:$CLIENT_PORT,CONTROLLER://localhost:$CTRL_PORT

inter.broker.listener.name=PLAINTEXT
controller.listener.names=CONTROLLER
listener.security.protocol.map=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT

# Dossier où ce nœud stocke ses données (un dossier différent par nœud !)
log.dirs=$KAFKA_DATA/node-$N

# Valeurs par défaut des nouveaux topics
num.partitions=3
default.replication.factor=3
min.insync.replicas=2

# Topics internes : répliqués sur les 3 nœuds
offsets.topic.replication.factor=3
transaction.state.log.replication.factor=3
transaction.state.log.min.isr=2
share.coordinator.state.topic.replication.factor=3
share.coordinator.state.topic.min.isr=2

# Rétention par défaut : 7 jours
log.retention.hours=168
CONF
  echo ">> Créé : $CONF_DIR/server-$N.properties (ports $CLIENT_PORT / $CTRL_PORT)"
done
