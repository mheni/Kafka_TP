# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Projet Vélib - Éléments communs : connexion à Kafka, noms des topics, lecture des stations.
"""
import json
import os

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
REGISTRY_URL = os.getenv("REGISTRY_URL", "http://localhost:8081")

# Les topics du projet (créés par scripts/01_creer_topics.sh)
STATIONS = "velib-stations"                 # état des stations, en JSON (10 partitions)
STATIONS_AVRO = "velib-stations-avro"       # le même état, en Avro (jalon 4)
STATIONS_VIDES = "velib-stations-vides"     # événements "vide" / "disponible" (jalon 3)
INDICATEURS = "velib-indicateurs-villes"    # indicateurs par ville, topic compacté (jalon 5)
ERREURS = "velib-erreurs"                   # messages invalides (dead letter topic)

CHAMPS_OBLIGATOIRES = ("number", "contract_name", "available_bikes", "available_bike_stands", "bike_stands")


def config_kafka(**autres):
    """Configuration de connexion. Si KAFKA_USER est défini, connexion au cluster sécurisé
    de l'atelier 10 (SASL_SSL + SCRAM-SHA-512)."""
    config = {"bootstrap.servers": BOOTSTRAP}
    if os.getenv("KAFKA_USER"):
        config.update({
            "security.protocol": "SASL_SSL",
            "sasl.mechanism": "SCRAM-SHA-512",
            "sasl.username": os.environ["KAFKA_USER"],
            "sasl.password": os.getenv("KAFKA_PASSWORD", ""),
            "ssl.ca.location": os.getenv("KAFKA_CA", os.path.expanduser("~/kafka-securite/certs/ca.crt")),
        })
    config.update(autres)
    return config


def cle_station(station):
    """Clé d'une station : le numéro n'est unique que dans une ville, d'où "ville-numéro"."""
    return f"{station['contract_name'].lower()}-{station['number']}"


def lire_station(octets):
    """Décode une station JSON. Lève ValueError si elle est invalide."""
    try:
        station = json.loads(octets)
    except (TypeError, ValueError) as e:
        raise ValueError(f"JSON illisible : {e}") from None
    if not isinstance(station, dict):
        raise ValueError("une station doit être un objet JSON")  # noqa: TRY004 (une seule exception à gérer)
    manquants = [c for c in CHAMPS_OBLIGATOIRES if c not in station]
    if manquants:
        raise ValueError(f"champs manquants : {', '.join(manquants)}")
    return station


def est_vide(station):
    """Une station ouverte sans aucun vélo disponible."""
    return station.get("status", "OPEN") == "OPEN" and station["available_bikes"] == 0
