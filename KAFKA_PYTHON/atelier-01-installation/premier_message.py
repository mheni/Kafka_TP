#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 1 - Partie B.2 : envoyer un message puis le relire.

Équivalent des commandes kafka-console-producer.sh et kafka-console-consumer.sh,
mais on voit en plus OÙ le message a été écrit (partition, offset).

Lancement :  python premier_message.py
"""
import os
import time
import uuid
from datetime import datetime

from confluent_kafka import Consumer, Producer

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
TOPIC = "atelier1-test"


def accuse_reception(erreur, message):
    """Fonction appelée par la bibliothèque quand le broker a répondu (callback)."""
    if erreur is not None:
        print(f"Échec de l'envoi : {erreur}")
    else:
        print(f"  -> topic {message.topic()}, partition {message.partition()}, "
              f"offset {message.offset()}")


def produire(texte):
    producer = Producer({"bootstrap.servers": BOOTSTRAP})
    # Kafka ne transporte que des octets : on encode le texte en UTF-8.
    # produce() est asynchrone : il dépose le message dans une file d'envoi.
    producer.produce(TOPIC, value=texte.encode("utf-8"), on_delivery=accuse_reception)
    print(f'Message envoyé : "{texte}"')
    # flush() attend que tous les messages en file soient envoyés et acquittés ;
    # c'est pendant flush() que la fonction accuse_reception est appelée.
    producer.flush(10)


def consommer(texte_attendu):
    consumer = Consumer({
        "bootstrap.servers": BOOTSTRAP,
        # Un nouveau groupe à chaque lancement : il n'a aucun offset enregistré...
        "group.id": f"atelier1-{uuid.uuid4()}",
        # ... donc "earliest" le fait partir du début du topic (comme --from-beginning)
        "auto.offset.reset": "earliest",
    })
    consumer.subscribe([TOPIC])
    print(f"Lecture du topic {TOPIC} (10 secondes maximum)...")

    trouve = False
    fin = time.time() + 10
    try:
        while not trouve and time.time() < fin:
            # poll() demande un message au cluster, en attendant au plus 0,5 seconde
            message = consumer.poll(0.5)
            if message is None:
                continue                      # rien de nouveau pour l'instant
            if message.error():
                print(f"Erreur : {message.error()}")
                continue
            valeur = message.value().decode("utf-8")
            print(f"  lu : partition {message.partition()}, offset {message.offset()} -> {valeur}")
            if valeur == texte_attendu:
                trouve = True
    finally:
        consumer.close()                      # quitte proprement le groupe

    if trouve:
        print("Succès : le message envoyé a bien été relu.")
    else:
        print("Message non retrouvé : vérifiez que le cluster tourne et que le topic existe.")


if __name__ == "__main__":
    texte = f"Bonjour depuis Python à {datetime.now():%H:%M:%S}"
    produire(texte)
    consommer(texte)
