#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 3 - Partie B.4 : mesurer l'effet de linger.ms, batch.size et de la compression.

Le programme envoie 100 000 messages avec plusieurs configurations et affiche, pour
chacune, le débit et la taille moyenne des lots, lue dans les statistiques internes
de la bibliothèque.

Lancement :  python mesure_batching.py
"""
import json
import os
import time

from confluent_kafka import Producer

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
TOPIC = "perf-test"
NOMBRE = 100_000

# Un message de 200 caractères, un peu répétitif comme de vraies données JSON
VALEUR = ('{"compte":"FR76-0000","montant":10.0,"devise":"EUR","statut":"VALIDE"}' * 3)[:200].encode()

CONFIGURATIONS = [
    ("linger=0, 16 Ko, aucune", 0, 16384, "none"),
    ("linger=20, 16 Ko, aucune", 20, 16384, "none"),
    ("linger=20, 256 Ko, aucune", 20, 262144, "none"),
    ("linger=20, 256 Ko, lz4", 20, 262144, "lz4"),
    ("linger=20, 256 Ko, zstd", 20, 262144, "zstd"),
]


def mesurer(nom, linger, batch_size, compression):
    statistiques = {}

    def recevoir_stats(texte_json):
        """La bibliothèque envoie ses statistiques internes, au format JSON, à intervalles réguliers."""
        statistiques.update(json.loads(texte_json))

    producer = Producer({
        "bootstrap.servers": BOOTSTRAP,
        "acks": "all",
        "linger.ms": linger,
        "batch.size": batch_size,
        "compression.type": compression,
        "queue.buffering.max.messages": 200_000,   # file locale assez grande pour le test
        "statistics.interval.ms": 500,
        "stats_cb": recevoir_stats,
    })

    debut = time.time()
    for _ in range(NOMBRE):
        producer.produce(TOPIC, value=VALEUR)
        producer.poll(0)
    producer.flush(60)
    secondes = time.time() - debut
    producer.poll(0.6)                    # laisser arriver un dernier relevé de statistiques

    # Taille moyenne des lots envoyés pour ce topic (octets, après compression)
    lot_moyen = statistiques.get("topics", {}).get(TOPIC, {}).get("batchsize", {}).get("avg", 0)
    print(f"{nom:<26} {NOMBRE / secondes:>14.0f} {lot_moyen:>17.0f}")


def main():
    print(f"{'Configuration':<26} {'Débit (msg/s)':>14} {'Lot moyen (oct.)':>17}")
    for configuration in CONFIGURATIONS:
        mesurer(*configuration)


if __name__ == "__main__":
    main()
