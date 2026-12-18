#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 8 - Partie B.2 : traitement SANS état, en consume-transform-produce.

    python filtre_commandes.py

Lit commandes-flux, garde les commandes de 100 € ou plus, ajoute le montant TTC
et écrit le résultat dans commandes-importantes-python.
Garantie : au moins une fois (at-least-once).
"""
import json
import os
import sys

from confluent_kafka import Consumer, KafkaException, Producer

from transformations import lire_commande, transformer

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
ENTREE = "commandes-flux"
SORTIE = "commandes-importantes-python"


def main():
    consumer = Consumer({
        "bootstrap.servers": BOOTSTRAP,
        "group.id": "filtre-python",
        "auto.offset.reset": "earliest",
        "enable.auto.commit": False,     # on valide nous-mêmes, APRÈS l'écriture des résultats
    })
    producer = Producer({
        "bootstrap.servers": BOOTSTRAP,
        "acks": "all",
        "enable.idempotence": True,      # pas de doublon en cas de nouvel essai d'envoi (atelier 3)
        "partitioner": "murmur2_random", # même partitionnement que Java et les outils console
    })
    consumer.subscribe([ENTREE])
    print(f"{ENTREE} -> {SORTIE}. Ctrl+C pour arrêter.")

    lus = gardes = 0
    try:
        while True:
            # 1. CONSUME : un lot de messages (jusqu'à 100, attente maximale 1 s)
            messages = consumer.consume(100, 1.0)
            if not messages:
                continue
            for m in messages:
                if m.error():
                    raise KafkaException(m.error())
                lus += 1
                # 2. TRANSFORM
                resultat = transformer(lire_commande(m.value()))
                if resultat is None:
                    continue
                # 3. PRODUCE, avec la même clé (le client)
                producer.produce(SORTIE, key=m.key(), value=json.dumps(resultat, ensure_ascii=False))
                gardes += 1
                print(f"  {m.key().decode():<6} commande {resultat['id']} : "
                      f"{resultat['montant']} € HT -> {resultat['montant_ttc']} € TTC")
            # 4. Attendre que TOUS les résultats soient écrits, PUIS valider les offsets d'entrée.
            #    Un arrêt brutal entre les deux : le lot sera retraité -> doublons possibles en sortie.
            if producer.flush(30) > 0:
                sys.exit("Des résultats n'ont pas pu être écrits : arrêt sans valider les offsets")
            consumer.commit(asynchronous=False)
            print(f"[lot validé] {lus} commandes lues, {gardes} transmises")
    except KeyboardInterrupt:
        pass
    finally:
        consumer.close()


if __name__ == "__main__":
    main()
