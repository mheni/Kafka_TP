#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Projet Vélib - Jalons 2 et 3 : le moniteur des stations.

Version améliorée du TP « Créer votre première application Kafka » :
  - affiche les variations de vélos disponibles de chaque station (+2, -1...) ;
  - publie un événement dans velib-stations-vides quand une station devient vide,
    puis quand elle a de nouveau des vélos ;
  - envoie les messages invalides dans velib-erreurs au lieu de planter ;
  - valide les offsets après traitement (au moins une fois).

    python moniteur.py          (lancez-en plusieurs : les partitions sont réparties)
"""
import json
import time

from confluent_kafka import Consumer, KafkaException, Producer

from commun import (
    ERREURS,
    STATIONS,
    STATIONS_VIDES,
    config_kafka,
    est_vide,
    lire_station,
)


def analyser(etat, cle, station):
    """Compare une station à son état précédent.

    Renvoie (variation de vélos ou None, événement "vide"/"disponible" ou None).
    """
    avant = etat.get(cle)
    etat[cle] = station
    if avant is None:                       # première fois qu'on voit cette station
        return None, ("vide" if est_vide(station) else None)
    variation = station["available_bikes"] - avant["available_bikes"]
    evenement = None
    if est_vide(station) and not est_vide(avant):
        evenement = "vide"
    elif est_vide(avant) and not est_vide(station):
        evenement = "disponible"
    return (variation or None), evenement


def main():
    consumer = Consumer(config_kafka(**{
        "group.id": "velib-monitor-stations", "auto.offset.reset": "latest",
        "enable.auto.commit": False,
    }))
    producer = Producer(config_kafka(acks="all", **{"enable.idempotence": True,
                                                    "partitioner": "murmur2_random"}))

    def sur_affectation(_consumer, partitions):
        print(f"[rééquilibrage] partitions reçues : {sorted(p.partition for p in partitions)}")

    consumer.subscribe([STATIONS], on_assign=sur_affectation)
    etat = {}   # clé de station -> dernier état connu (seulement pour NOS partitions)
    print(f"Surveillance de {STATIONS}. Ctrl+C pour arrêter.")
    try:
        while True:
            messages = consumer.consume(500, 1.0)
            for m in messages:
                if m.error():
                    raise KafkaException(m.error())
                cle = m.key().decode() if m.key() else None
                try:
                    station = lire_station(m.value())
                except ValueError as e:
                    producer.produce(ERREURS, key=m.key(), value=m.value(), headers={
                        "erreur": str(e), "source": "moniteur",
                        "origine": f"{m.topic()}/{m.partition()}/{m.offset()}"})
                    continue
                variation, evenement = analyser(etat, cle, station)
                if variation:
                    print(f"{variation:+d} {station.get('address', '?')} ({station['contract_name']})")
                if evenement:
                    producer.produce(STATIONS_VIDES, key=cle, value=json.dumps({
                        "station": cle, "evenement": evenement, "nom": station.get("name"),
                        "adresse": station.get("address"), "ville": station["contract_name"],
                        "places": station["bike_stands"], "horodatage": int(time.time() * 1000),
                    }, ensure_ascii=False))
            if messages:
                producer.flush(30)
                consumer.commit(asynchronous=False)
    except KeyboardInterrupt:
        pass
    finally:
        consumer.close()


if __name__ == "__main__":
    main()
