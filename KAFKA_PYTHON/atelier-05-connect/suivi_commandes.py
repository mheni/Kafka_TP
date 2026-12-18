#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 5 - Partie B.3 : lire les événements de changement publiés par Debezium.

Chaque message du topic boutique.public.commandes décrit UN changement d'une ligne :
    {"before": {...} ou null, "after": {...} ou null, "op": "c|u|d|r", "source": {...}, ...}
Le programme les traduit en phrases. Il comprend aussi le format simplifié produit
par la transformation ExtractNewRecordState (étape 8 de la partie A).

Lancement :  python suivi_commandes.py
"""
import json
import os

from confluent_kafka import Consumer

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9092,localhost:9192,localhost:9292")
TOPIC = "boutique.public.commandes"

OPERATIONS = {"c": "NOUVELLE", "r": "EXISTANTE", "u": "MODIFIÉE", "d": "SUPPRIMÉE"}


def decrire(ligne):
    """Résumé d'une ligne de la table commandes."""
    return (f"commande {ligne['id']} : {ligne['client']}, « {ligne['produit']} », "
            f"{ligne['montant']} €, {ligne['statut']}")


def traiter(cle, valeur):
    """Traduit un événement Debezium (ou simplifié) en texte."""
    if valeur is None:
        # Tombstone : message sans valeur, envoyé après une suppression pour la compaction
        print(f"  (tombstone pour la clé {cle})")
        return

    evenement = json.loads(valeur)

    if "op" not in evenement:
        # Format simplifié (ExtractNewRecordState) : la ligne elle-même, à plat
        op = evenement.get("__op", "?")
        print(f"[{OPERATIONS.get(op, op)}] {decrire(evenement)}")
        return

    op = evenement["op"]
    avant, apres = evenement["before"], evenement["after"]
    # ts_ms de "source" : l'heure du changement dans la base (en millisecondes)
    delai = evenement["ts_ms"] - evenement["source"]["ts_ms"]

    if op in ("c", "r"):
        print(f"[{OPERATIONS[op]}] {decrire(apres)}")
    elif op == "u":
        changes = [f"{col}: {avant[col]} -> {apres[col]}"
                   for col in apres if avant is not None and avant.get(col) != apres[col]]
        print(f"[MODIFIÉE] commande {apres['id']} : {', '.join(changes) or 'aucun changement visible'}")
    elif op == "d":
        print(f"[SUPPRIMÉE] {decrire(avant)}")
    print(f"           (capté par Debezium {delai} ms après le changement dans la base)")


def main():
    consumer = Consumer({
        "bootstrap.servers": BOOTSTRAP,
        "group.id": "suivi-commandes",
        "auto.offset.reset": "earliest",
    })
    consumer.subscribe([TOPIC])
    print(f"Lecture de {TOPIC}. Ctrl+C pour arrêter.")
    try:
        while True:
            message = consumer.poll(1.0)
            if message is None:
                continue
            if message.error():
                print(f"Erreur : {message.error()}")
                continue
            cle = message.key().decode() if message.key() else None
            valeur = message.value().decode() if message.value() is not None else None
            traiter(cle, valeur)
    except KeyboardInterrupt:
        pass
    finally:
        consumer.close()


if __name__ == "__main__":
    main()
