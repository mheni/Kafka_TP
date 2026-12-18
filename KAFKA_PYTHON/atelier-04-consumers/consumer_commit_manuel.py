#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 4 - Partie B.3 : valider (commit) les offsets soi-même, après le traitement.

Argument : nombre de messages après lequel simuler un plantage (0 = jamais).
Lancement :  python consumer_commit_manuel.py 7
"""
import os
import sys

from confluent_kafka import Consumer

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
TOPIC = "commandes-groupes"
GROUPE = "comptabilite"


def quand_attribuees(consumer, partitions):
    """Affiche les offsets validés du groupe : c'est là que la lecture va reprendre."""
    for p in consumer.committed(partitions, timeout=10):
        # Un offset négatif signifie "aucun offset validé" : auto.offset.reset s'applique
        texte = p.offset if p.offset >= 0 else "aucun (début du topic)"
        print(f"Partition {p.partition} : offset validé = {texte}")


def traiter(message):
    """Le "traitement métier" : ici, un simple affichage."""
    print(f"  traité : partition {message.partition()} | offset {message.offset():<5} | "
          f"{message.value().decode()}")


def main():
    crash_apres = int(sys.argv[1]) if len(sys.argv) > 1 else 0

    consumer = Consumer({
        "bootstrap.servers": BOOTSTRAP,
        "group.id": GROUPE,
        "auto.offset.reset": "earliest",
        # On désactive le commit automatique : c'est le programme qui décide quand valider
        "enable.auto.commit": False,
    })
    consumer.subscribe([TOPIC], on_assign=quand_attribuees)
    print(f'Groupe "{GROUPE}" : commit manuel après chaque lot.'
          + (f" Plantage simulé après {crash_apres} messages." if crash_apres else ""))

    traites = 0
    try:
        while True:
            # consume() renvoie un lot de 5 messages au plus (attente maximale : 1 s)
            lot = consumer.consume(num_messages=5, timeout=1.0)
            valides = [m for m in lot if not m.error()]
            for message in valides:
                traiter(message)
                traites += 1
                if crash_apres and traites == crash_apres:
                    # os._exit() arrête le programme brutalement, comme une panne :
                    # pas de commit, pas de close()
                    print(f"!!! PLANTAGE SIMULÉ après {traites} messages, avant le commit")
                    os._exit(1)
            if valides:
                # commit synchrone : valide la position atteinte (offset du dernier
                # message traité + 1, par partition) et attend la confirmation du broker
                consumer.commit(asynchronous=False)
                print(f"    commit effectué ({len(valides)} messages validés)")
    except KeyboardInterrupt:
        pass
    finally:
        consumer.close()


if __name__ == "__main__":
    main()
