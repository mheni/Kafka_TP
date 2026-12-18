#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 5 - Partie B.2 : une application qui écrit dans PostgreSQL, sans rien savoir de Kafka.

Toutes les 2 secondes, elle enregistre une nouvelle commande ; une fois sur trois,
elle passe aussi une commande existante au statut PAYEE. Debezium capte chaque
changement et le publie dans Kafka.

Lancement :  python application_boutique.py          (sans fin, Ctrl+C pour arrêter)
             python application_boutique.py 10       (10 commandes puis arrêt)
"""
import os
import random
import sys
import time

import psycopg

# Connexion avec l'utilisateur de l'APPLICATION (pas celui de Debezium)
CONNEXION = os.getenv(
    "BOUTIQUE_DB",
    "host=localhost port=5432 dbname=boutique user=boutique_app password=app_mdp")

CLIENTS = ["alice", "bruno", "chloe", "dora", "elias", "farah"]
PRODUITS = [("Vélo de ville", 349.90), ("Casque", 59.00), ("Antivol", 24.50),
            ("Lumière avant", 19.90), ("Pompe", 15.00), ("Sacoche", 39.90)]


def main():
    maximum = int(sys.argv[1]) if len(sys.argv) > 1 else 0     # 0 = sans fin
    numero = 0
    # "with" ferme la connexion à la fin ; autocommit : chaque requête est validée aussitôt
    with psycopg.connect(CONNEXION, autocommit=True) as conn:
        print("Connecté à PostgreSQL. Ctrl+C pour arrêter.")
        try:
            while maximum == 0 or numero < maximum:
                numero += 1
                client = random.choice(CLIENTS)
                produit, prix = random.choice(PRODUITS)

                # INSERT ... RETURNING id : PostgreSQL renvoie le numéro attribué
                ligne = conn.execute(
                    "INSERT INTO commandes (client, produit, montant) VALUES (%s, %s, %s) RETURNING id",
                    (client, produit, prix)).fetchone()
                print(f"INSERT commande {ligne[0]} : {client} achète « {produit} » ({prix:.2f} €)")

                if numero % 3 == 0:
                    # Une commande NOUVELLE au hasard passe au statut PAYEE
                    payee = conn.execute(
                        "UPDATE commandes SET statut = 'PAYEE' WHERE id = ("
                        "  SELECT id FROM commandes WHERE statut = 'NOUVELLE' ORDER BY random() LIMIT 1"
                        ") RETURNING id").fetchone()
                    if payee:
                        print(f"UPDATE commande {payee[0]} : statut NOUVELLE -> PAYEE")
                time.sleep(2)
        except KeyboardInterrupt:
            pass
    print("Application arrêtée.")


if __name__ == "__main__":
    main()
