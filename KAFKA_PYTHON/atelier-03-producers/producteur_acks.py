#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 3 - Partie B.2 : voir l'accusé de réception (ack) de chaque message.

Arguments : niveau d'acks (0, 1 ou all), topic, nombre de messages.
Lancement :  python producteur_acks.py all paiements 10
"""
import os
import sys
import time

from confluent_kafka import Producer

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
latences = []          # temps de réponse de chaque message, en secondes


def accuse_reception(erreur, message):
    """Callback : appelé quand le producer reçoit l'ack du broker (ou une erreur)."""
    valeur = message.value().decode("utf-8")
    if erreur is not None:
        print(f"  {valeur:<14} ÉCHEC : {erreur}")
        return
    # latency() : temps écoulé entre produce() et la réception de l'ack
    latences.append(message.latency())
    # Avec acks=0, le broker ne répond pas : l'offset est inconnu (valeur négative)
    print(f"  {valeur:<14} partition {message.partition()}, offset {message.offset():<5} "
          f"({message.latency() * 1000:.2f} ms)")


def main():
    acks = sys.argv[1] if len(sys.argv) > 1 else "all"
    topic = sys.argv[2] if len(sys.argv) > 2 else "paiements"
    nombre = int(sys.argv[3]) if len(sys.argv) > 3 else 10

    producer = Producer({
        "bootstrap.servers": BOOTSTRAP,
        "partitioner": "murmur2_random",        # même partitionneur que Java (atelier 2)
        # Le niveau d'accusé de réception demandé au broker
        "acks": acks,
        # L'idempotence exige acks=all. Attention : contrairement à Java,
        # librdkafka ne l'active PAS par défaut. On l'active quand acks=all.
        "enable.idempotence": acks == "all",
    })

    print(f"Envoi de {nombre} messages dans {topic} avec acks={acks}\n")
    for i in range(1, nombre + 1):
        producer.produce(topic, key=f"compte-{i % 3}".encode(),
                         value=f"paiement n°{i}".encode(), on_delivery=accuse_reception)
        # poll() laisse la bibliothèque traiter les réponses reçues et appeler les callbacks
        producer.poll(0)
        time.sleep(0.1)                          # un message toutes les 100 ms : plus lisible
    producer.flush(10)

    if latences:
        print(f"\nTemps de réponse moyen : {sum(latences) / len(latences) * 1000:.2f} ms")


if __name__ == "__main__":
    main()
