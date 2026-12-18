#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 6 - Partie B.2 : administrer Schema Registry par le code.

    python gestion_schemas.py                         liste les sujets, leurs versions, le mode
    python gestion_schemas.py tester schemas/commande-v3-incompatible.avsc
                                                      teste la compatibilité d'un schéma
    python gestion_schemas.py mode FULL               change le mode de compatibilité du sujet

Le sujet utilisé est commandes-avro-value (stratégie par défaut : <topic>-value).
"""
import os
import sys

from confluent_kafka.schema_registry import Schema, SchemaRegistryClient

REGISTRY_URL = os.getenv("SCHEMA_REGISTRY_URL", "http://localhost:8081")
SUJET = "commandes-avro-value"


def lister(client):
    print(f"Mode de compatibilité global : {client.get_compatibility()}")
    for sujet in client.get_subjects():
        versions = client.get_versions(sujet)
        derniere = client.get_latest_version(sujet)
        print(f"\nSujet {sujet} : versions {versions}")
        print(f"  dernière version : {derniere.version}, identifiant de schéma : {derniere.schema_id}")
        print(f"  schéma : {derniere.schema.schema_str[:120]}...")


def tester(client, fichier):
    with open(fichier, encoding="utf-8") as f:
        candidat = Schema(f.read(), schema_type="AVRO")
    # verbose=True : en cas d'incompatibilité, le registre explique pourquoi
    compatible = client.test_compatibility(SUJET, candidat, verbose=True)
    print(f"{fichier} est {'COMPATIBLE' if compatible else 'INCOMPATIBLE'} "
          f"avec la dernière version de {SUJET}")


def changer_mode(client, niveau):
    nouveau = client.set_compatibility(subject_name=SUJET, level=niveau)
    print(f"Mode de compatibilité de {SUJET} : {nouveau}")


def main():
    client = SchemaRegistryClient({"url": REGISTRY_URL})
    if len(sys.argv) >= 3 and sys.argv[1] == "tester":
        tester(client, sys.argv[2])
    elif len(sys.argv) >= 3 and sys.argv[1] == "mode":
        changer_mode(client, sys.argv[2])
    else:
        lister(client)


if __name__ == "__main__":
    main()
