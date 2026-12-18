#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 10 - Partie B.3 : un consumer qui se connecte au cluster sécurisé.

    KAFKA_USER=bruno KAFKA_PASSWORD=bruno-secret python consumer_securise.py [groupe]

Pour lire dans un groupe, il faut DEUX autorisations : lire le topic (Read sur
le topic) et utiliser le groupe (Read sur le groupe).
"""
import sys

from confluent_kafka import Consumer

from securite import GROUPE, TOPIC, config_securite, expliquer, utilisateur


def sur_erreur(erreur):
    print(f"Refusé : {expliquer(erreur)}")


def main():
    groupe = sys.argv[1] if len(sys.argv) > 1 else GROUPE
    config = config_securite()
    config.update({"group.id": groupe, "auto.offset.reset": "earliest", "error_cb": sur_erreur})
    consumer = Consumer(config)
    consumer.subscribe([TOPIC])
    print(f"Connexion en tant que {utilisateur()}, groupe {groupe}, topic {TOPIC}. Ctrl+C pour arrêter.")
    try:
        while True:
            m = consumer.poll(1.0)
            if m is None:
                continue
            if m.error():
                # Un refus d'autorisation (topic ou groupe) arrive comme un message en erreur
                print(f"Refusé : {expliquer(m.error())}")
                if not m.error().retriable():
                    break
                continue
            print(f"partition {m.partition()} offset {m.offset()} | {m.key().decode()} = {m.value().decode()}")
    except KeyboardInterrupt:
        pass
    finally:
        consumer.close()


if __name__ == "__main__":
    main()
