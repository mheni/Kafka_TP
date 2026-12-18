#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 6 - Partie B.3 : un producer qui envoie des commandes au format Avro.

Le schéma est lu dans un fichier .avsc. À l'envoi, le sérialiseur :
  1. enregistre le schéma dans Schema Registry (s'il n'y est pas encore) ;
  2. vérifie que la commande respecte le schéma ;
  3. écrit : 1 octet "magique" (0) + l'identifiant du schéma (4 octets) + les données Avro.

Lancement :  python producteur_avro.py schemas/commande-v1.avsc 5
             python producteur_avro.py schemas/commande-v2.avsc 5
"""
import json
import os
import random
import sys

from confluent_kafka import Producer
from confluent_kafka.schema_registry import SchemaRegistryClient
from confluent_kafka.schema_registry.avro import AvroSerializer
from confluent_kafka.schema_registry.error import SchemaRegistryError
from confluent_kafka.serialization import MessageField, SerializationContext, StringSerializer

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
REGISTRY_URL = os.getenv("SCHEMA_REGISTRY_URL", "http://localhost:8081")
TOPIC = "commandes-avro"


def creer_commande(numero, champs):
    """Construit une commande (un dictionnaire) avec les champs prévus par le schéma."""
    commande = {
        "id": numero,
        "client": random.choice(["alice", "bruno", "chloe", "dora"]),
        "produit": random.choice(["Vélo de ville", "Casque", "Antivol"]),
        "montant": random.choice([349.90, 59.00, 24.50]),
    }
    if "devise" in champs:
        commande["devise"] = random.choice(["EUR", "USD"])
    if "ville" in champs:
        commande["ville"] = random.choice(["Tunis", "Lyon", "Toulouse"])
    return commande


def main():
    fichier = sys.argv[1] if len(sys.argv) > 1 else "schemas/commande-v1.avsc"
    nombre = int(sys.argv[2]) if len(sys.argv) > 2 else 5

    with open(fichier, encoding="utf-8") as f:
        schema_texte = f.read()
    champs = [c["name"] for c in json.loads(schema_texte)["fields"]]

    registre = SchemaRegistryClient({"url": REGISTRY_URL})
    # Le sérialiseur Avro : il connaît le schéma et le registre
    serialiseur_valeur = AvroSerializer(registre, schema_texte,
                                        conf={"auto.register.schemas": True})
    serialiseur_cle = StringSerializer("utf_8")

    producer = Producer({"bootstrap.servers": BOOTSTRAP})
    print(f"Schéma {fichier} : champs {champs}")

    for numero in range(1, nombre + 1):
        commande = creer_commande(numero, champs)
        try:
            # La sérialisation a lieu ICI, avant l'envoi : une commande invalide ou un schéma
            # refusé par le registre provoque une erreur immédiate
            valeur = serialiseur_valeur(commande, SerializationContext(TOPIC, MessageField.VALUE))
        except SchemaRegistryError as e:
            print(f"Schéma refusé par Schema Registry (HTTP {e.http_status_code}) : {e.error_message}")
            return
        except (TypeError, ValueError) as e:
            print(f"Commande refusée : elle ne respecte pas le schéma ({e})")
            continue
        producer.produce(TOPIC, key=serialiseur_cle(str(commande["id"])), value=valeur)
        print(f"Envoyé : {commande}  ({len(valeur)} octets ; identifiant de schéma "
              f"{int.from_bytes(valeur[1:5], 'big')})")
    producer.flush(10)


if __name__ == "__main__":
    main()
