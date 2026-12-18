#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 6 - Partie B.4 : un consumer qui lit des commandes Avro, quelle que soit leur version.

Pour chaque message, le désérialiseur lit l'identifiant du schéma (octets 1 à 4),
récupère ce schéma dans Schema Registry (une seule fois, puis il le garde en cache)
et décode les données.

Lancement :  python consumer_avro.py
"""
import os

from confluent_kafka import Consumer
from confluent_kafka.schema_registry import SchemaRegistryClient
from confluent_kafka.schema_registry.avro import AvroDeserializer
from confluent_kafka.serialization import MessageField, SerializationContext

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
REGISTRY_URL = os.getenv("SCHEMA_REGISTRY_URL", "http://localhost:8081")
TOPIC = "commandes-avro"


def main():
    registre = SchemaRegistryClient({"url": REGISTRY_URL})
    # Sans schéma fourni, le désérialiseur utilise le schéma d'ÉCRITURE de chaque message
    deserialiseur = AvroDeserializer(registre)

    consumer = Consumer({
        "bootstrap.servers": BOOTSTRAP,
        "group.id": "consumer-avro",
        "auto.offset.reset": "earliest",
    })
    consumer.subscribe([TOPIC])
    print(f"Lecture de {TOPIC}. Ctrl+C pour arrêter.")
    try:
        while True:
            message = consumer.poll(1.0)
            if message is None:
                continue
            if message.error():
                print(f"Erreur : {message.error()}")
                continue
            octets = message.value()
            schema_id = int.from_bytes(octets[1:5], "big")
            commande = deserialiseur(octets, SerializationContext(TOPIC, MessageField.VALUE))
            # .get() : un champ absent des anciennes versions du schéma n'existe pas dans le dictionnaire
            print(f"[schéma {schema_id}] commande {commande['id']} : {commande['client']}, "
                  f"{commande['produit']}, {commande['montant']} {commande.get('devise', '(pas de devise)')}"
                  + (f", {commande['ville']}" if commande.get("ville") else ""))
    except KeyboardInterrupt:
        pass
    finally:
        consumer.close()


if __name__ == "__main__":
    main()
