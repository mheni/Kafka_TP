#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Projet Vélib - Jalon 5 : les indicateurs par ville (traitement de flux avec état).

Garde le dernier état de chaque station, et publie toutes les 10 secondes, pour
chaque ville, dans le topic compacté velib-indicateurs-villes (clé : la ville) :
nombre de stations, vélos et places disponibles, stations vides, taux de remplissage.

Au démarrage, relit velib-stations depuis le début pour reconstruire l'état.

    python indicateurs.py
"""
import json
import time

from confluent_kafka import OFFSET_BEGINNING, Consumer, KafkaException, Producer

from commun import INDICATEURS, STATIONS, config_kafka, est_vide, lire_station


def calculer(etat):
    """etat : clé de station -> station. Renvoie ville -> indicateurs."""
    villes = {}
    for station in etat.values():
        v = villes.setdefault(station["contract_name"].lower(), {
            "stations": 0, "velos": 0, "places_libres": 0, "emplacements": 0, "stations_vides": 0})
        v["stations"] += 1
        v["velos"] += station["available_bikes"]
        v["places_libres"] += station["available_bike_stands"]
        v["emplacements"] += station["bike_stands"]
        v["stations_vides"] += 1 if est_vide(station) else 0
    for v in villes.values():
        v["taux_remplissage"] = round(v["velos"] / v["emplacements"], 3) if v["emplacements"] else 0.0
    return villes


def main():
    consumer = Consumer(config_kafka(**{"group.id": "velib-indicateurs", "enable.auto.commit": False}))
    producer = Producer(config_kafka(acks="all", **{"enable.idempotence": True,
                                                    "partitioner": "murmur2_random"}))

    def depuis_le_debut(cons, partitions):
        # Reconstruire l'état : relire tout l'historique disponible (rétention : 1 h)
        for p in partitions:
            p.offset = OFFSET_BEGINNING
        cons.assign(partitions)

    consumer.subscribe([STATIONS], on_assign=depuis_le_debut)
    etat = {}
    prochaine_publication = time.monotonic() + 10
    print(f"{STATIONS} -> {INDICATEURS}, publication toutes les 10 s. Ctrl+C pour arrêter.")
    try:
        while True:
            for m in consumer.consume(1000, 1.0):
                if m.error():
                    raise KafkaException(m.error())
                try:
                    etat[m.key().decode()] = lire_station(m.value())
                except (ValueError, AttributeError):
                    continue   # le moniteur se charge déjà des messages invalides
            if time.monotonic() >= prochaine_publication:
                for ville, indicateurs in sorted(calculer(etat).items()):
                    producer.produce(INDICATEURS, key=ville, value=json.dumps(indicateurs))
                    print(f"{ville:<12} {indicateurs['velos']:>5} vélos, {indicateurs['stations_vides']:>3} "
                          f"station(s) vide(s), remplissage {indicateurs['taux_remplissage']:.0%}")
                producer.flush(30)
                prochaine_publication += 10
    except KeyboardInterrupt:
        pass
    finally:
        consumer.close()


if __name__ == "__main__":
    main()
