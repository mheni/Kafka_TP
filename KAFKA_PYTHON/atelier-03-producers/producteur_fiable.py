#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 3 - Partie B.3 : un producer configuré pour ne pas perdre de messages,
qui envoie un paiement toutes les 500 ms jusqu'à Ctrl+C.

Lancement :  python producteur_fiable.py                  (topic paiements-strict)
             python producteur_fiable.py paiements
"""
import os
import sys
import time

from confluent_kafka import Producer

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
bilan = {"reussis": 0, "echoues": 0}


def accuse_reception(erreur, message):
    """Callback : distingue les succès, les erreurs passagères et les erreurs définitives."""
    valeur = message.value().decode("utf-8")
    if erreur is None:
        bilan["reussis"] += 1
        print(f"OK     {valeur:<24} -> partition {message.partition()}, offset {message.offset()}")
    else:
        bilan["echoues"] += 1
        # retriable() : une erreur passagère, que le producer a déjà réessayée jusqu'à
        # delivery.timeout.ms ; les autres sont définitives
        nature = "passagère" if erreur.retriable() else "définitive"
        print(f"ÉCHEC  {valeur:<24} -> {erreur.name()} : {erreur.str()} (erreur {nature})")


def main():
    topic = sys.argv[1] if len(sys.argv) > 1 else "paiements-strict"

    producer = Producer({
        "bootstrap.servers": BOOTSTRAP,
        "partitioner": "murmur2_random",
        # ---- Durabilité : l'écriture n'est confirmée que si toutes les copies à jour l'ont
        "acks": "all",
        # ---- Pas de doublon en cas de nouvel essai (désactivé par défaut dans librdkafka !)
        "enable.idempotence": True,
        # ---- Délais : chaque requête attend 5 s ; un message est abandonné après 15 s
        #      au total, nouveaux essais compris (300 s par défaut dans librdkafka)
        "request.timeout.ms": 5000,
        "delivery.timeout.ms": 15000,
        # ---- Débit : regrouper les messages pendant 10 ms et compresser les lots
        "linger.ms": 10,
        "compression.type": "lz4",
    })

    print(f"Envoi d'un paiement toutes les 500 ms dans {topic} (Ctrl+C pour arrêter)")
    numero = 0
    try:
        while True:
            numero += 1
            try:
                producer.produce(topic, key=f"compte-{numero % 5}".encode(),
                                 value=f"paiement n°{numero} de 10 €".encode(),
                                 on_delivery=accuse_reception)
            except BufferError:
                # La file d'envoi locale est pleine (le cluster ne suit pas) : on patiente
                print("File d'envoi pleine : attente...")
                producer.poll(1)
            producer.poll(0)        # traiter les accusés de réception reçus
            time.sleep(0.5)
    except KeyboardInterrupt:
        pass
    finally:
        restants = producer.flush(20)   # envoyer ce qui reste avant de quitter
        print(f"\nBilan : {bilan['reussis']} réussis, {bilan['echoues']} échoués, "
              f"{restants} non envoyés")


if __name__ == "__main__":
    main()
