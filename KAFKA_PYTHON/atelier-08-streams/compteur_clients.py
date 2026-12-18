#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 8 - Partie B.3 : traitement AVEC état, en consume-transform-produce.

    python compteur_clients.py

Compte les commandes et cumule les montants de chaque client. L'état (un
dictionnaire en mémoire) est publié à chaque mise à jour dans le topic compacté
stats-clients-python. Au démarrage, l'état est RECONSTRUIT en relisant ce topic :
c'est exactement ce que Kafka Streams fait automatiquement avec ses topics
"changelog".
"""
import json
import os
import sys

from confluent_kafka import (
    OFFSET_BEGINNING,
    Consumer,
    KafkaException,
    Producer,
    TopicPartition,
)

from transformations import appliquer_commande, lire_commande

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
ENTREE = "commandes-flux"
ETAT = "stats-clients-python"


def restaurer_etat():
    """Relit le topic compacté du début à la fin et reconstruit le dictionnaire d'état."""
    lecteur = Consumer({"bootstrap.servers": BOOTSTRAP, "group.id": "compteur-python-restauration",
                        "enable.auto.commit": False})
    partitions = lecteur.list_topics(ETAT, timeout=10).topics[ETAT].partitions
    # Pour chaque partition : jusqu'où lire (high watermark = offset du prochain message)
    a_lire = {}
    for p in partitions:
        _bas, haut = lecteur.get_watermark_offsets(TopicPartition(ETAT, p), timeout=10)
        if haut > 0:
            a_lire[p] = haut
    lecteur.assign([TopicPartition(ETAT, p, OFFSET_BEGINNING) for p in a_lire])

    etat = {}
    while a_lire:
        m = lecteur.poll(1.0)
        if m is None:
            continue
        if m.error():
            raise KafkaException(m.error())
        etat[m.key().decode()] = json.loads(m.value())   # la dernière valeur d'une clé gagne
        if m.offset() + 1 >= a_lire.get(m.partition(), 0):
            a_lire.pop(m.partition(), None)
    lecteur.close()
    return etat


def main():
    etat = restaurer_etat()
    print(f"État restauré depuis {ETAT} : {len(etat)} client(s)")
    for client, stats in sorted(etat.items()):
        print(f"  {client:<6} {stats['nb']} commande(s), {stats['total']} €")

    consumer = Consumer({"bootstrap.servers": BOOTSTRAP, "group.id": "compteur-python",
                         "auto.offset.reset": "earliest", "enable.auto.commit": False})
    producer = Producer({"bootstrap.servers": BOOTSTRAP, "acks": "all", "enable.idempotence": True,
                         "partitioner": "murmur2_random"})
    consumer.subscribe([ENTREE])
    print(f"Comptage de {ENTREE}. Ctrl+C pour arrêter.")
    try:
        while True:
            messages = consumer.consume(100, 1.0)
            for m in messages:
                if m.error():
                    raise KafkaException(m.error())
                commande = lire_commande(m.value())
                if commande is None or m.key() is None:
                    continue
                client = m.key().decode()
                stats = appliquer_commande(etat, client, commande)
                producer.produce(ETAT, key=client, value=json.dumps(stats))
                print(f"  {client:<6} {stats['nb']:>3} commande(s), total {stats['total']:>9.2f} €")
            if messages:
                if producer.flush(30) > 0:
                    sys.exit("État non publié : arrêt sans valider les offsets")
                consumer.commit(asynchronous=False)
    except KeyboardInterrupt:
        pass
    finally:
        consumer.close()


if __name__ == "__main__":
    main()
