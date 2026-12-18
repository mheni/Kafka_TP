#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 4 - Partie B.2 : un consumer membre d'un groupe, qui affiche les partitions
qu'on lui attribue ou retire à chaque rééquilibrage.

Arguments : nom du groupe (facturation), protocole (classic ou consumer).
Lancez-le dans plusieurs terminaux pour voir les partitions se répartir :
    python consumer_groupe.py facturation classic
"""
import os
import sys

from confluent_kafka import Consumer

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
TOPIC = "commandes-groupes"
NOM = f"consumer-{os.getpid()}"          # un nom lisible : "consumer-" + numéro de processus


def numeros(partitions):
    return sorted(p.partition for p in partitions)


def quand_attribuees(consumer, partitions):
    """Appelée à chaque rééquilibrage, avec les partitions confiées à ce consumer."""
    print(f">>> {NOM} reçoit les partitions : {numeros(partitions)}")


def quand_retirees(consumer, partitions):
    """Appelée quand des partitions sont retirées à ce consumer."""
    if partitions:
        print(f"<<< {NOM} rend les partitions : {numeros(partitions)}")


def main():
    groupe = sys.argv[1] if len(sys.argv) > 1 else "facturation"
    protocole = sys.argv[2] if len(sys.argv) > 2 else "classic"

    consumer = Consumer({
        "bootstrap.servers": BOOTSTRAP,
        # Le groupe : tous les consumers qui ont le même group.id se partagent les partitions
        "group.id": groupe,
        "client.id": NOM,
        # Point de départ quand le groupe n'a encore aucun offset enregistré
        "auto.offset.reset": "earliest",
        # "classic" : protocole historique ; "consumer" : nouveau protocole (KIP-848, Kafka 4.0)
        "group.protocol": protocole,
        # Le commit des offsets est automatique (enable.auto.commit=True par défaut),
        # toutes les 5 secondes (auto.commit.interval.ms).
    })

    consumer.subscribe([TOPIC], on_assign=quand_attribuees, on_revoke=quand_retirees)
    print(f'{NOM} a rejoint le groupe "{groupe}" (protocole {protocole}). Ctrl+C pour quitter.')
    try:
        while True:
            message = consumer.poll(0.5)
            if message is None:
                continue
            if message.error():
                print(f"Erreur : {message.error()}")
                continue
            cle = message.key().decode() if message.key() else None
            print(f"  partition {message.partition()} | offset {message.offset():<5} | "
                  f"{str(cle):<9} | {message.value().decode()}")
    except KeyboardInterrupt:
        pass
    finally:
        # close() valide les derniers offsets et prévient le groupe : rééquilibrage immédiat
        consumer.close()
        print(f"{NOM} a quitté le groupe.")


if __name__ == "__main__":
    main()
