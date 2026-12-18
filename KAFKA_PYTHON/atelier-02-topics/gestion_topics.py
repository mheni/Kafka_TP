#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 2 - Partie B.2 : administrer un topic par le code.

Équivalent de : kafka-topics.sh --create / --describe / --alter
                kafka-configs.sh --alter --add-config

Lancement :  python gestion_topics.py
"""
import os

from confluent_kafka import KafkaError, KafkaException, TopicCollection
from confluent_kafka.admin import (
    AdminClient,
    AlterConfigOpType,
    ConfigEntry,
    ConfigResource,
    NewPartitions,
    NewTopic,
    ResourceType,
)

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
TOPIC = "atelier2-code"


def ids(noeuds):
    """Transforme une liste de nœuds en '1,2,3'."""
    return ",".join(str(n.id) for n in noeuds)


def decrire(admin):
    """Affiche la description du topic, comme kafka-topics.sh --describe."""
    # describe_topics renvoie un dictionnaire {nom du topic: future}
    description = admin.describe_topics(TopicCollection([TOPIC]))[TOPIC].result()
    print()
    print(f"Topic {description.name} : {len(description.partitions)} partition(s)")
    for p in description.partitions:
        leader = p.leader.id if p.leader is not None else "aucun"
        print(f"  Partition {p.id}  Leader: {leader}  Replicas: {ids(p.replicas)}  Isr: {ids(p.isr)}")
    print()
    return description


def main():
    admin = AdminClient({"bootstrap.servers": BOOTSTRAP})

    # 1. Créer le topic : nom, 3 partitions, 3 copies, et un réglage propre au topic
    nouveau = NewTopic(TOPIC, num_partitions=3, replication_factor=3,
                       config={"retention.ms": "86400000"})          # 1 jour
    futures = admin.create_topics([nouveau])      # {nom du topic: future}
    try:
        futures[TOPIC].result()
        print(f"Topic créé : {TOPIC}")
    except KafkaException as e:
        erreur = e.args[0]                         # un objet KafkaError
        if erreur.code() == KafkaError.TOPIC_ALREADY_EXISTS:
            print(f"Le topic {TOPIC} existe déjà : on continue.")
        else:
            raise

    # 2. Le décrire : partitions, leader, copies, ISR
    description = decrire(admin)

    # 3. Modifier un réglage : rétention à 1 heure (équivalent de --add-config)
    ressource = ConfigResource(
        ResourceType.TOPIC, TOPIC,
        incremental_configs=[ConfigEntry("retention.ms", "3600000",
                                         incremental_operation=AlterConfigOpType.SET)])
    for future in admin.incremental_alter_configs([ressource]).values():
        future.result()

    lecture = ConfigResource(ResourceType.TOPIC, TOPIC)
    config = admin.describe_configs([lecture])[lecture].result()   # {nom du réglage: ConfigEntry}
    print(f"retention.ms vaut maintenant : {config['retention.ms'].value}")

    # 4. Passer à 4 partitions (on ne peut qu'augmenter)
    if len(description.partitions) < 4:
        for future in admin.create_partitions([NewPartitions(TOPIC, 4)]).values():
            future.result()
        print("Nombre de partitions augmenté à 4.")
    decrire(admin)

    # 5. Lister les topics du cluster (sans les topics internes)
    topics = sorted(t for t in admin.list_topics(timeout=10).topics if not t.startswith("__"))
    print(f"Topics du cluster : {topics}")


if __name__ == "__main__":
    main()
