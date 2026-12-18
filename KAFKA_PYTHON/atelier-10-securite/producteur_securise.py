#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 10 - Partie B.2 : un producer qui se connecte au cluster sécurisé.

    KAFKA_USER=alice KAFKA_PASSWORD=alice-secret python producteur_securise.py [nombre] [topic]
"""
import json
import sys

from confluent_kafka import KafkaError, Producer

from securite import TOPIC, config_securite, expliquer, utilisateur

refus = []


def sur_erreur(erreur):
    """Erreurs globales du client (authentification, TLS...), signalées par librdkafka."""
    refus.append(erreur)
    print(f"Refusé : {expliquer(erreur)}")


def sur_livraison(erreur, message):
    """Résultat de chaque envoi : c'est ici qu'arrive un refus d'autorisation sur le topic."""
    if erreur:
        refus.append(erreur)
        print(f"Refusé : {expliquer(erreur)}")
    else:
        print(f"Envoyé : {message.key().decode()} -> partition {message.partition()}, offset {message.offset()}")


def main():
    nombre = int(sys.argv[1]) if len(sys.argv) > 1 else 5
    topic = sys.argv[2] if len(sys.argv) > 2 else TOPIC
    config = config_securite()
    config.update({"acks": "all", "error_cb": sur_erreur,
                   "message.timeout.ms": 10000})   # échouer vite en cas de refus
    producer = Producer(config)

    print(f"Connexion en tant que {utilisateur()}, envoi dans {topic}")
    for i in range(1, nombre + 1):
        valeur = json.dumps({"id": i, "client": utilisateur(), "montant": 10 * i})
        producer.produce(topic, key=f"commande-{i}", value=valeur, on_delivery=sur_livraison)
        producer.poll(0)
        if any(e.code() in (KafkaError._AUTHENTICATION, KafkaError.SASL_AUTHENTICATION_FAILED)
               for e in refus):
            break
    producer.flush(15)


if __name__ == "__main__":
    main()
