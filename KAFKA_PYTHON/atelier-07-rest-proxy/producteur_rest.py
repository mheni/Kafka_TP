#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 7 - Partie B.3 : produire des messages avec l'API v3 de REST Proxy.

    python producteur_rest.py [nombre] [topic]

Chaque commande est envoyée par un POST HTTP, avec une clé (le client) et une
valeur JSON. REST Proxy répond avec la partition et l'offset du message.
"""
import random
import sys
from collections import Counter

from rest_commun import TOPIC, ErreurRest, appeler, identifiant_cluster

CLIENTS = ["alice", "bruno", "chloe", "dora", "emile"]
PRODUITS = [("Vélo de ville", 349.90), ("Casque", 59.00), ("Antivol", 24.50), ("Pompe", 15.00)]


def creer_enregistrement(numero):
    client = random.choice(CLIENTS)
    produit, montant = random.choice(PRODUITS)
    return {
        # Clé en JSON (le texte "alice", guillemets compris) : le consumer v2 au format
        # json décode la clé ET la valeur comme du JSON.
        "key": {"type": "JSON", "data": client},
        "value": {"type": "JSON", "data": {"id": numero, "client": client,
                                           "produit": produit, "montant": montant}},
    }


def main():
    nombre = int(sys.argv[1]) if len(sys.argv) > 1 else 10
    topic = sys.argv[2] if len(sys.argv) > 2 else TOPIC
    try:
        cid = identifiant_cluster()
    except ErreurRest as e:
        sys.exit(f"REST Proxy injoignable ou en erreur : {e}")

    par_partition = Counter()
    for numero in range(1, nombre + 1):
        enregistrement = creer_enregistrement(numero)
        try:
            r = appeler("POST", f"/v3/clusters/{cid}/topics/{topic}/records", enregistrement)
        except ErreurRest as e:
            # Erreur sur toute la requête : topic introuvable, corps invalide...
            sys.exit(f"Requête refusée : {e}")
        # Attention : l'API v3 peut répondre HTTP 200 même si l'enregistrement a échoué.
        # Le vrai résultat est dans error_code (200 = succès).
        if r.get("error_code", 200) != 200:
            print(f"Échec de la commande {numero} : {r.get('message')}")
            continue
        par_partition[r["partition_id"]] += 1
        print(f"Commande {numero} ({enregistrement['key']['data']:<6}) -> "
              f"partition {r['partition_id']}, offset {r['offset']}")

    print(f"\nRépartition par partition : {dict(sorted(par_partition.items()))}")


if __name__ == "__main__":
    main()
