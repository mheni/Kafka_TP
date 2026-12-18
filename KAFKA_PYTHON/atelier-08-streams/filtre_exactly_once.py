#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 8 - Partie B.4 : consume-transform-produce EXACTEMENT UNE FOIS (transactions).

    python filtre_exactly_once.py               fonctionnement normal
    python filtre_exactly_once.py --panne 3     plante au milieu de la 3e transaction

Même traitement que filtre_commandes.py, mais l'écriture des résultats ET la
validation des offsets d'entrée font partie d'une même transaction : soit les
deux ont lieu, soit aucun.
"""
import json
import os
import sys

from confluent_kafka import Consumer, KafkaException, Producer, TopicPartition

from transformations import lire_commande, transformer

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
ENTREE = "commandes-flux"
SORTIE = "commandes-importantes-eos"


def main():
    panne = int(sys.argv[2]) if len(sys.argv) > 2 and sys.argv[1] == "--panne" else 0

    consumer = Consumer({
        "bootstrap.servers": BOOTSTRAP,
        "group.id": "eos-python",
        "auto.offset.reset": "earliest",
        "enable.auto.commit": False,         # les offsets sont validés DANS la transaction
        "isolation.level": "read_committed", # ne lire que des données validées
    })
    producer = Producer({
        "bootstrap.servers": BOOTSTRAP,
        # Identifiant stable de ce producer transactionnel. En redémarrant avec le même
        # identifiant, le nouveau producer "évince" l'ancien et annule sa transaction en cours.
        "transactional.id": "eos-python-1",
        "partitioner": "murmur2_random",
    })
    producer.init_transactions()    # active idempotence + acks=all, et annule une transaction laissée ouverte
    consumer.subscribe([ENTREE])
    print(f"{ENTREE} -> {SORTIE} (transactions). Ctrl+C pour arrêter.")

    numero = 0
    try:
        while True:
            messages = consumer.consume(100, 1.0)
            if not messages:
                continue
            numero += 1
            producer.begin_transaction()
            prochains = {}   # (topic, partition) -> prochain offset à lire
            try:
                for m in messages:
                    if m.error():
                        raise KafkaException(m.error())
                    prochains[(m.topic(), m.partition())] = m.offset() + 1
                    resultat = transformer(lire_commande(m.value()))
                    if resultat is not None:
                        producer.produce(SORTIE, key=m.key(),
                                         value=json.dumps(resultat, ensure_ascii=False))
                if numero == panne:
                    producer.flush()   # les résultats sont écrits... mais pas validés
                    print(f"!! Panne simulée pendant la transaction {numero}")
                    os._exit(1)
                # Les offsets d'entrée rejoignent la transaction
                offsets = [TopicPartition(t, p, o) for (t, p), o in prochains.items()]
                producer.send_offsets_to_transaction(offsets, consumer.consumer_group_metadata())
                producer.commit_transaction()
                print(f"[transaction {numero} validée] {len(messages)} commandes lues")
            except KafkaException as e:
                print(f"Erreur, transaction {numero} annulée : {e}")
                producer.abort_transaction()
                # Le plus simple : s'arrêter. Au redémarrage, la lecture reprend aux
                # derniers offsets validés, et le lot est retraité.
                sys.exit(1)
    except KeyboardInterrupt:
        pass
    finally:
        consumer.close()


if __name__ == "__main__":
    main()
