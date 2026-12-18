#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Projet Vélib - Jalon 1 : le collecteur.

Interroge l'API JCDecaux à intervalle régulier et publie l'état de chaque station
dans le topic velib-stations (clé : "ville-numéro").

    JCDECAUX_API_KEY=... python collecteur.py                  toutes les villes, toutes les 60 s
    JCDECAUX_API_KEY=... JCDECAUX_CONTRACT=lyon python collecteur.py   une seule ville
    python collecteur.py --simulation                          sans clé ni Internet : données simulées
    python collecteur.py --simulation --avro                   publie aussi en Avro (jalon 4)

Options : --intervalle <secondes> (60 par défaut, 10 en simulation)
"""
import argparse
import copy
import json
import os
import random
import sys
import time
import urllib.error
import urllib.request

from confluent_kafka import Producer

from commun import (
    ERREURS,
    REGISTRY_URL,
    STATIONS,
    STATIONS_AVRO,
    cle_station,
    config_kafka,
)

API = "https://api.jcdecaux.com/vls/v1/stations"
FICHIER_SIMULATION = os.path.join(os.path.dirname(os.path.abspath(__file__)), "donnees", "stations-exemple.json")


def lire_api(cle_api, contrat=None):
    """Appelle l'API JCDecaux v1 et renvoie la liste des stations."""
    url = f"{API}?apiKey={cle_api}" + (f"&contract={contrat}" if contrat else "")
    with urllib.request.urlopen(url, timeout=20) as reponse:
        return json.loads(reponse.read().decode())


class Simulation:
    """Fait évoluer les stations du fichier d'exemple, comme le ferait la réalité."""

    def __init__(self, fichier=FICHIER_SIMULATION, graine=None):
        with open(fichier, encoding="utf-8") as f:
            self.stations = json.load(f)
        self.hasard = random.Random(graine)

    def lire(self):
        maintenant = int(time.time() * 1000)
        for s in self.stations:
            if self.hasard.random() < 0.4:   # 40 % des stations bougent à chaque appel
                variation = self.hasard.choice([-3, -2, -1, -1, 1, 1, 2, 3])
                velos = min(max(s["available_bikes"] + variation, 0), s["bike_stands"])
                if velos != s["available_bikes"]:
                    s["available_bikes"] = velos
                    s["available_bike_stands"] = s["bike_stands"] - velos
                    s["last_update"] = maintenant
        return copy.deepcopy(self.stations)


def pour_avro(station):
    """Convertit une station de l'API en enregistrement du schéma EtatStation."""
    return {
        "contract_name": station["contract_name"], "number": int(station["number"]),
        "name": station.get("name", ""), "address": station.get("address", ""),
        "latitude": float(station.get("position", {}).get("lat", 0.0)),
        "longitude": float(station.get("position", {}).get("lng", 0.0)),
        "banking": bool(station.get("banking", False)), "bike_stands": int(station["bike_stands"]),
        "available_bikes": int(station["available_bikes"]),
        "available_bike_stands": int(station["available_bike_stands"]),
        "status": station.get("status", "OPEN"), "last_update": int(station.get("last_update") or 0),
    }


def creer_serialiseur_avro():
    from confluent_kafka.schema_registry import SchemaRegistryClient
    from confluent_kafka.schema_registry.avro import AvroSerializer
    chemin = os.path.join(os.path.dirname(os.path.abspath(__file__)), "schemas", "etat-station.avsc")
    with open(chemin, encoding="utf-8") as f:
        return AvroSerializer(SchemaRegistryClient({"url": REGISTRY_URL}), f.read())


def main():
    parser = argparse.ArgumentParser(description="Collecteur des stations JCDecaux")
    parser.add_argument("--simulation", action="store_true", help="données simulées, sans clé d'API")
    parser.add_argument("--avro", action="store_true", help=f"publier aussi en Avro dans {STATIONS_AVRO}")
    parser.add_argument("--intervalle", type=int, help="secondes entre deux appels")
    args = parser.parse_args()

    if args.simulation:
        source, intervalle = Simulation(), args.intervalle or 10
        lire = source.lire
    else:
        cle_api = os.getenv("JCDECAUX_API_KEY")   # jamais dans le code !
        if not cle_api:
            sys.exit("Indiquez votre clé : JCDECAUX_API_KEY=... (ou utilisez --simulation)")
        contrat = os.getenv("JCDECAUX_CONTRACT")
        intervalle = args.intervalle or 60          # l'API est mise à jour environ chaque minute

        def lire():
            return lire_api(cle_api, contrat)

    producer = Producer(config_kafka(**{
        "acks": "all", "enable.idempotence": True,   # fiabilité (atelier 3)
        "compression.type": "lz4", "linger.ms": 20,   # débit : des lots compressés
        "partitioner": "murmur2_random",              # même partitionnement que Java
    }))
    serialiseur = None
    if args.avro:
        from confluent_kafka.serialization import MessageField, SerializationContext
        serialiseur = creer_serialiseur_avro()
        contexte = SerializationContext(STATIONS_AVRO, MessageField.VALUE)

    derniers = {}   # clé -> last_update déjà publié : on ne republie pas une station inchangée
    print(f"Collecte {'simulée' if args.simulation else 'JCDecaux'} toutes les {intervalle} s -> {STATIONS}")
    try:
        while True:
            debut = time.monotonic()
            try:
                stations = lire()
            except (urllib.error.URLError, TimeoutError, ValueError) as e:
                print(f"Appel à l'API impossible ({e}) : nouvel essai au prochain cycle")
                stations = []
            publiees = invalides = 0
            for station in stations:
                try:
                    cle = cle_station(station)
                except (KeyError, AttributeError, TypeError):
                    producer.produce(ERREURS, value=json.dumps(station),
                                     headers={"erreur": "station sans numéro ni ville", "source": "collecteur"})
                    invalides += 1
                    continue
                if derniers.get(cle) == station.get("last_update"):
                    continue
                derniers[cle] = station.get("last_update")
                producer.produce(STATIONS, key=cle, value=json.dumps(station, ensure_ascii=False))
                if serialiseur:
                    try:
                        producer.produce(STATIONS_AVRO, key=cle, value=serialiseur(pour_avro(station), contexte))
                    except (KeyError, TypeError, ValueError) as e:
                        producer.produce(ERREURS, key=cle, value=json.dumps(station),
                                         headers={"erreur": f"conversion Avro : {e}", "source": "collecteur"})
                        invalides += 1
                publiees += 1
                producer.poll(0)
            producer.flush(30)
            print(f"{time.strftime('%H:%M:%S')} {len(stations)} stations lues, {publiees} publiées"
                  f" (changées), {invalides} invalides")
            time.sleep(max(intervalle - (time.monotonic() - debut), 0))
    except KeyboardInterrupt:
        pass
    finally:
        producer.flush(30)


if __name__ == "__main__":
    main()
