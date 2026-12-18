#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 9 - Partie B.2 : un exporteur Prometheus du retard (lag) des consumers.

    python exporteur_lag.py

Les brokers Kafka ne publient pas le lag des groupes : il faut le calculer.
À chaque collecte de Prometheus (toutes les 10 s), ce programme :
  1. liste les groupes de consumers ;
  2. lit leurs offsets validés (committed) ;
  3. lit les offsets de fin (log-end offsets) des mêmes partitions ;
  4. publie lag = offset de fin - offset validé, sur http://localhost:9308/metrics

Les noms des métriques reprennent ceux de kafka_exporter, un exporteur très
répandu : le tableau de bord fonctionne avec l'un ou l'autre.
"""
import os
import time

from confluent_kafka import ConsumerGroupTopicPartitions, KafkaException, TopicPartition
from confluent_kafka.admin import AdminClient, OffsetSpec
from prometheus_client import start_http_server
from prometheus_client.core import REGISTRY, GaugeMetricFamily

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
PORT = int(os.getenv("PORT", "9308"))


def calculer_lags(admin):
    """Renvoie une liste de (groupe, topic, partition, offset validé, offset de fin, lag)."""
    groupes = [g.group_id for g in admin.list_consumer_groups(request_timeout=10).result().valid]
    lignes = []
    for groupe in groupes:
        try:
            reponse = admin.list_consumer_group_offsets(
                [ConsumerGroupTopicPartitions(groupe)], request_timeout=10)[groupe].result()
        except KafkaException as e:  # groupe supprimé entre-temps, groupe d'un autre type...
            print(f"Groupe {groupe} ignoré : {e}")
            continue
        valides = {(tp.topic, tp.partition): tp.offset
                   for tp in reponse.topic_partitions if tp.offset >= 0}
        if not valides:
            continue
        demande = {TopicPartition(t, p): OffsetSpec.latest() for (t, p) in valides}
        fins = {(tp.topic, tp.partition): f.result().offset
                for tp, f in admin.list_offsets(demande, request_timeout=10).items()}
        for (topic, partition), valide in sorted(valides.items()):
            fin = fins[(topic, partition)]
            lignes.append((groupe, topic, partition, valide, fin, max(fin - valide, 0)))
    return lignes


class CollecteurLag:
    """Appelé par prometheus_client à chaque requête sur /metrics."""

    def __init__(self, admin):
        self.admin = admin

    def collect(self):
        debut = time.monotonic()
        lag = GaugeMetricFamily("kafka_consumergroup_lag",
                                "Retard d'un groupe sur une partition, en messages",
                                labels=["consumergroup", "topic", "partition"])
        valide = GaugeMetricFamily("kafka_consumergroup_current_offset",
                                   "Offset validé par le groupe",
                                   labels=["consumergroup", "topic", "partition"])
        fin = GaugeMetricFamily("kafka_topic_partition_current_offset",
                                "Offset de fin de la partition (prochain message écrit)",
                                labels=["topic", "partition"])
        try:
            lignes, succes = calculer_lags(self.admin), 1
        except KafkaException as e:   # cluster injoignable...
            print(f"Calcul des lags impossible : {e}")
            lignes, succes = [], 0
        vues = set()
        for groupe, topic, partition, off_valide, off_fin, retard in lignes:
            etiquettes = [groupe, topic, str(partition)]
            lag.add_metric(etiquettes, retard)
            valide.add_metric(etiquettes, off_valide)
            if (topic, partition) not in vues:   # une seule série par partition
                fin.add_metric([topic, str(partition)], off_fin)
                vues.add((topic, partition))
        yield lag
        yield valide
        yield fin
        yield GaugeMetricFamily("kafka_lag_exporter_succes",
                                "1 si le dernier calcul a réussi, 0 sinon", value=succes)
        yield GaugeMetricFamily("kafka_lag_exporter_collecte_secondes",
                                "Durée du calcul des lags", value=time.monotonic() - debut)


def main():
    admin = AdminClient({"bootstrap.servers": BOOTSTRAP})
    REGISTRY.register(CollecteurLag(admin))
    start_http_server(PORT)
    print(f"Exporteur de lag : http://localhost:{PORT}/metrics (Ctrl+C pour arrêter)")
    try:
        while True:
            time.sleep(3600)
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
