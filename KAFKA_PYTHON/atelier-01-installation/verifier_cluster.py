#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 1 - Partie B.1 : se connecter au cluster et afficher son état.

Ce programme fait par le code ce que font les commandes :
    kafka-cluster.sh cluster-id
    kafka-topics.sh --list
(L'état détaillé du quorum KRaft n'est pas exposé par la bibliothèque Python :
 on utilise pour cela kafka-metadata-quorum.sh, voir partie A.)

Lancement :  python verifier_cluster.py
"""
import os

from confluent_kafka.admin import AdminClient

# Adresse(s) d'entrée dans le cluster. On peut la changer sans modifier le code :
#   KAFKA_BOOTSTRAP=localhost:9292 python verifier_cluster.py
BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")


def decrire(noeud):
    """Présente un nœud sous la forme 'id=2 (localhost:9192)'."""
    return f"id={noeud.id} ({noeud.host}:{noeud.port})"


def main():
    # 1. La configuration du client : un simple dictionnaire
    admin = AdminClient({"bootstrap.servers": BOOTSTRAP})

    # 2. Description du cluster. L'appel est asynchrone : il renvoie un "future",
    #    et .result() attend la réponse du cluster (10 secondes maximum ici).
    cluster = admin.describe_cluster(request_timeout=10).result()

    print("=== Cluster ===")
    print(f"Identifiant du cluster : {cluster.cluster_id}")
    # En mode KRaft, le "controller" renvoyé aux clients est un broker choisi au
    # hasard : le vrai contrôleur actif est le LeaderId de kafka-metadata-quorum.sh.
    print(f"Nœud contacté pour l'administration : {decrire(cluster.controller)}")
    print(f"Nombre de nœuds (brokers) : {len(cluster.nodes)}")
    for noeud in sorted(cluster.nodes, key=lambda n: n.id):
        print(f"  - {decrire(noeud)}")

    # 3. Liste des topics, avec leur nombre de partitions
    metadonnees = admin.list_topics(timeout=10)
    topics = sorted(t for t in metadonnees.topics if not t.startswith("__"))
    print()
    print(f"=== Topics ({len(topics)}) ===")
    for nom in topics:
        nb = len(metadonnees.topics[nom].partitions)
        print(f"  - {nom} : {nb} partition(s)")


if __name__ == "__main__":
    main()
