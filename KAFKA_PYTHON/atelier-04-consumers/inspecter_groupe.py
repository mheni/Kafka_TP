#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 4 - Partie B.4 : inspecter un groupe par le code (état, membres, offsets, lag).

Équivalent de : kafka-consumer-groups.sh --describe --group <groupe> (--members, --state)

Lancement :  python inspecter_groupe.py facturation
"""
import os
import sys

from confluent_kafka import ConsumerGroupTopicPartitions, TopicPartition
from confluent_kafka.admin import AdminClient, OffsetSpec

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")


def main():
    groupe = sys.argv[1] if len(sys.argv) > 1 else "facturation"
    admin = AdminClient({"bootstrap.servers": BOOTSTRAP})

    # 1. Description du groupe : état, type de protocole, membres et leurs partitions
    d = admin.describe_consumer_groups([groupe])[groupe].result()
    print(f"Groupe {groupe} | état : {d.state.name} | protocole : {d.type.name} | "
          f"coordinateur : nœud {d.coordinator.id}")
    print(f"Membres : {len(d.members)}")
    for m in d.members:
        parts = sorted(tp.partition for tp in m.assignment.topic_partitions)
        print(f"  - {m.client_id:<22} hôte {m.host:<15} partitions {parts}")

    # 2. Offsets validés (committed) par le groupe, par partition
    reponse = admin.list_consumer_group_offsets([ConsumerGroupTopicPartitions(groupe)])[groupe].result()
    valides = [tp for tp in reponse.topic_partitions if tp.offset >= 0]
    if not valides:
        print("Aucun offset validé pour ce groupe.")
        return

    # 3. Offsets de fin (log-end offset) des mêmes partitions
    demande = {TopicPartition(tp.topic, tp.partition): OffsetSpec.latest() for tp in valides}
    fins = {tp: f.result().offset for tp, f in admin.list_offsets(demande).items()}

    # 4. Lag = offset de fin - offset validé
    print()
    print(f"{'TOPIC':<20} {'PARTITION':<9} {'OFFSET VALIDÉ':<15} {'OFFSET DE FIN':<15} LAG")
    lag_total = 0
    for tp in sorted(valides, key=lambda t: (t.topic, t.partition)):
        fin = fins[TopicPartition(tp.topic, tp.partition)]
        lag_total += fin - tp.offset
        print(f"{tp.topic:<20} {tp.partition:<9} {tp.offset:<15} {fin:<15} {fin - tp.offset}")
    print(f"Lag total : {lag_total} message(s)")


if __name__ == "__main__":
    main()
