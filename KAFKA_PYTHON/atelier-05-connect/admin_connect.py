#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 5 - Partie B.4 : piloter Kafka Connect par son API REST, depuis Python.

    python admin_connect.py              affiche les connecteurs et l'état de leurs tâches
    python admin_connect.py redemarrer   redémarre les connecteurs et tâches en échec (FAILED)

Aucune bibliothèque Kafka ici : l'API REST de Kafka Connect se pilote en HTTP.
"""
import json
import os
import sys
import urllib.request

CONNECT_URL = os.getenv("CONNECT_URL", "http://localhost:8083")


def appeler(methode, chemin):
    """Envoie une requête HTTP à l'API REST et renvoie la réponse JSON (ou None)."""
    requete = urllib.request.Request(CONNECT_URL + chemin, method=methode)
    with urllib.request.urlopen(requete, timeout=10) as reponse:
        texte = reponse.read().decode()
        return json.loads(texte) if texte else None


def main():
    redemarrer = len(sys.argv) > 1 and sys.argv[1] == "redemarrer"

    # GET /connectors?expand=status : tous les connecteurs, avec leur état
    connecteurs = appeler("GET", "/connectors?expand=status")
    if not connecteurs:
        print("Aucun connecteur.")
        return

    for nom, infos in sorted(connecteurs.items()):
        statut = infos["status"]
        print(f"{nom:<20} type {statut['type']:<7} connecteur : {statut['connector']['state']}")
        en_echec = statut["connector"]["state"] == "FAILED"
        for tache in statut["tasks"]:
            print(f"    tâche {tache['id']} sur {tache['worker_id']} : {tache['state']}")
            if tache["state"] == "FAILED":
                en_echec = True
                # La première ligne de la trace Java suffit souvent à comprendre l'erreur
                print(f"      erreur : {tache.get('trace', '').splitlines()[0]}")
        if en_echec and redemarrer:
            # POST .../restart?includeTasks=true&onlyFailed=true : ne relance que ce qui a échoué
            appeler("POST", f"/connectors/{nom}/restart?includeTasks=true&onlyFailed=true")
            print(f"    -> redémarrage demandé pour {nom}")


if __name__ == "__main__":
    main()
