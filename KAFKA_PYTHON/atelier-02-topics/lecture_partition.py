#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 2 - Partie B.4 : lire une partition précise, du début à la fin.

Équivalent de : kafka-console-consumer.sh --partition N --offset earliest

Lancement :  python lecture_partition.py              (topic commandes, partition 0)
             python lecture_partition.py commandes 2
"""
import os
import sys

from confluent_kafka import OFFSET_BEGINNING, Consumer, TopicPartition

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")


def texte(octets):
    return None if octets is None else octets.decode("utf-8")


def main():
    topic = sys.argv[1] if len(sys.argv) > 1 else "commandes"
    numero = int(sys.argv[2]) if len(sys.argv) > 2 else 0

    consumer = Consumer({
        "bootstrap.servers": BOOTSTRAP,
        # La bibliothèque exige un group.id, mais avec assign() on choisit soi-même la
        # partition et on n'enregistre aucune position. Les groupes : atelier 4.
        "group.id": "atelier2-lecture",
        "enable.auto.commit": False,
    })

    # Offsets de début et de fin de la partition ("watermarks").
    # La fin est le prochain offset qui sera écrit : on s'arrête quand on l'atteint.
    debut, fin = consumer.get_watermark_offsets(TopicPartition(topic, numero), timeout=10)
    print(f"Lecture de {topic}, partition {numero} (offsets {debut} à {fin - 1})")

    # assign : "je lis CETTE partition, à partir du début", sans passer par un groupe
    consumer.assign([TopicPartition(topic, numero, OFFSET_BEGINNING)])

    try:
        derniere_position = debut - 1
        attentes_vides = 0
        while derniere_position < fin - 1 and attentes_vides < 5:
            message = consumer.poll(1.0)
            if message is None:
                attentes_vides += 1            # sécurité : on abandonne après 5 s sans message
                continue
            attentes_vides = 0
            if message.error():
                print(f"Erreur : {message.error()}")
                break
            print(f"  offset {message.offset():<4} clé={str(texte(message.key())):<10} "
                  f"valeur={texte(message.value())}")
            derniere_position = message.offset()
    finally:
        consumer.close()
    print("Fin de la partition atteinte.")


if __name__ == "__main__":
    main()
