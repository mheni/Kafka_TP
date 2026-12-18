#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 9 - Partie B.3 : un consumer volontairement lent, qui affiche ses
propres métriques.

    python consumer_lent.py [pause en ms par message] [topic]

Chaque message est "traité" en <pause> millisecondes (20 ms par défaut, soit
au plus 50 messages/s) : si le topic reçoit plus, le retard augmente.

librdkafka calcule de nombreuses statistiques. Avec statistics.interval.ms, il
les fournit sous forme de JSON à la fonction stats_cb, à intervalle régulier.
"""
import json
import os
import sys
import time

from confluent_kafka import Consumer, KafkaException

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")


def afficher_statistiques(texte_json):
    """Appelée par librdkafka toutes les 5 s, avec ses statistiques en JSON."""
    stats = json.loads(texte_json)
    lag_total = 0
    for topic in stats.get("topics", {}).values():
        for numero, partition in topic.get("partitions", {}).items():
            # consumer_lag vaut -1 pour les partitions non assignées à ce consumer
            if numero != "-1" and partition.get("consumer_lag", -1) >= 0:
                lag_total += partition["consumer_lag"]
    print(f"[métriques client] messages reçus : {stats.get('rxmsgs', 0)}, "
          f"lag de ce consumer : {lag_total}, file d'attente locale : {stats.get('replyq', 0)}")


def main():
    pause = int(sys.argv[1]) / 1000 if len(sys.argv) > 1 else 0.02
    topic = sys.argv[2] if len(sys.argv) > 2 else "monitoring-demo"
    consumer = Consumer({
        "bootstrap.servers": BOOTSTRAP,
        "group.id": "groupe-lent",
        "auto.offset.reset": "earliest",
        "statistics.interval.ms": 5000,     # statistiques toutes les 5 s...
        "stats_cb": afficher_statistiques,  # ... transmises à cette fonction (pendant poll)
    })
    consumer.subscribe([topic])
    print(f"Lecture de {topic}, {pause * 1000:.0f} ms par message. Ctrl+C pour arrêter.")
    try:
        while True:
            m = consumer.poll(1.0)
            if m is None:
                continue
            if m.error():
                raise KafkaException(m.error())
            time.sleep(pause)   # le "traitement"
    except KeyboardInterrupt:
        pass
    finally:
        consumer.close()


if __name__ == "__main__":
    main()
