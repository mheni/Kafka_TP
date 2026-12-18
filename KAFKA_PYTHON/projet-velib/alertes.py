#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Projet Vélib - Jalon 3 : les alertes.

Lit velib-stations-vides et prévient l'utilisateur. Le TP suggérait un courriel :
ici, on affiche l'alerte et on l'ajoute au fichier alertes-velib.log. L'envoi
(lent) est séparé de la surveillance : un ralentissement ici ne retarde pas le moniteur.

    python alertes.py
"""
import json
import time

from confluent_kafka import Consumer, KafkaException

from commun import STATIONS_VIDES, config_kafka


def message_alerte(evt):
    heure = time.strftime("%H:%M:%S", time.localtime(evt["horodatage"] / 1000))
    if evt["evenement"] == "vide":
        return f"[{heure}] ALERTE : plus aucun vélo à {evt['nom']} ({evt['ville']})"
    return f"[{heure}] Fin d'alerte : des vélos sont de nouveau disponibles à {evt['nom']} ({evt['ville']})"


def main():
    consumer = Consumer(config_kafka(**{"group.id": "velib-alertes", "auto.offset.reset": "latest"}))
    consumer.subscribe([STATIONS_VIDES])
    print(f"En attente d'alertes sur {STATIONS_VIDES}. Ctrl+C pour arrêter.")
    try:
        with open("alertes-velib.log", "a", encoding="utf-8") as journal:
            while True:
                m = consumer.poll(1.0)
                if m is None:
                    continue
                if m.error():
                    raise KafkaException(m.error())
                texte = message_alerte(json.loads(m.value()))
                print(texte)
                journal.write(texte + "\n")
                journal.flush()
    except KeyboardInterrupt:
        pass
    finally:
        consumer.close()


if __name__ == "__main__":
    main()
