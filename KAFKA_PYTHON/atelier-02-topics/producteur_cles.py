#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 2 - Partie B.3 : prévoir la partition d'une clé, puis le vérifier.

Pour chaque clé, le programme :
  1. calcule lui-même la partition attendue : murmur2(clé) modulo nombre de partitions ;
  2. envoie des messages avec cette clé et relève la partition réellement choisie.
À la fin, il envoie un "tombstone" (valeur nulle) dans le topic compacté etat-stations.

Lancement :  python producteur_cles.py
"""
import os
from collections import defaultdict

from confluent_kafka import Producer

from partitionneur import partition_attendue

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
TOPIC = "commandes"

# Clé -> ensemble des partitions réellement utilisées
observees = defaultdict(set)


def accuse_reception(erreur, message):
    """Callback : appelé quand le broker a répondu."""
    if erreur is not None:
        print(f"Échec pour {message.key()} : {erreur}")
    else:
        observees[message.key().decode("utf-8")].add(message.partition())


def main():
    producer = Producer({
        "bootstrap.servers": BOOTSTRAP,
        # IMPORTANT : librdkafka (la base de confluent-kafka) n'utilise PAS le même
        # partitionneur par défaut que Java. "murmur2_random" reproduit celui de Java
        # et de la console : une même clé ira dans la même partition, quel que soit
        # le langage du producer.
        "partitioner": "murmur2_random",
    })

    # Le nombre de partitions est lu dans les métadonnées du cluster
    nb_partitions = len(producer.list_topics(TOPIC, timeout=10).topics[TOPIC].partitions)
    print(f"Le topic {TOPIC} a {nb_partitions} partition(s).")

    for i in range(1, 4):                      # 3 messages par clé
        for c in range(1, 6):                  # 5 clés : client-1 ... client-5
            cle = f"client-{c}"
            producer.produce(TOPIC, key=cle.encode("utf-8"),
                             value=f"message {i} de {cle}".encode("utf-8"),
                             on_delivery=accuse_reception)
    producer.flush(10)                         # attendre tous les accusés de réception

    print()
    print(f"{'Clé':<10} {'Partition calculée':<20} Partition(s) observée(s)")
    for cle in sorted(observees):
        print(f"{cle:<10} {partition_attendue(cle, nb_partitions):<20} {sorted(observees[cle])}")

    # Tombstone : une clé avec une valeur nulle demande la suppression de cette clé
    # lors de la prochaine compaction du topic etat-stations (étape 8.2).
    producer.produce("etat-stations", key=b"station-2", value=None)
    producer.flush(10)
    print()
    print("Tombstone envoyé pour station-2 dans etat-stations.")


if __name__ == "__main__":
    main()
