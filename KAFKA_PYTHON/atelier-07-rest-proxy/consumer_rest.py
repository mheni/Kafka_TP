#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 7 - Partie B.4 : consommer des messages avec l'API v2 de REST Proxy.

    python consumer_rest.py [nom_instance]

Le cycle de vie d'un consumer REST :
  1. créer une instance de consumer dans un groupe   POST   /consumers/{groupe}
  2. l'abonner à un topic                            POST   .../subscription
  3. lire les messages, en boucle                    GET    .../records
  4. valider les offsets                             POST   .../offsets
  5. supprimer l'instance (Ctrl+C)                   DELETE /consumers/{groupe}/instances/{nom}
"""
import socket
import sys

from rest_commun import TOPIC, V2, V2_JSON, ErreurRest, appeler

GROUPE = "rest-groupe-python"


def main():
    nom = sys.argv[1] if len(sys.argv) > 1 else f"python-{socket.gethostname()}"
    instance = f"/consumers/{GROUPE}/instances/{nom}"

    # 1. Créer l'instance. Elle vit dans la mémoire de REST Proxy, pas dans ce programme.
    try:
        appeler("POST", f"/consumers/{GROUPE}", {
            "name": nom,
            "format": "json",               # les valeurs sont du JSON
            "auto.offset.reset": "earliest",
            "auto.commit.enable": "false",  # on valide nous-mêmes, après traitement
        }, type_contenu=V2)
    except ErreurRest as e:
        if e.code == 40902:  # une instance de ce nom existe déjà dans le groupe
            sys.exit(f"L'instance {nom} existe déjà : choisissez un autre nom, ou attendez "
                     f"qu'elle expire (5 min).")
        raise

    try:
        # 2. S'abonner au topic
        appeler("POST", f"{instance}/subscription", {"topics": [TOPIC]}, type_contenu=V2)
        print(f"Instance {nom} du groupe {GROUPE}, abonnée à {TOPIC}. Ctrl+C pour arrêter.")

        while True:
            # 3. Lire. Les premiers appels renvoient souvent [] : le consumer rejoint
            #    le groupe et reçoit ses partitions en arrière-plan.
            messages = appeler("GET", f"{instance}/records", accept=V2_JSON, timeout=3000)
            for m in messages:
                v = m["value"]
                print(f"partition {m['partition']} offset {m['offset']:>4} | clé {m['key']:<6} | "
                      f"commande {v.get('id')} : {v.get('produit')}, {v.get('montant')} €")
            if messages:
                # 4. Valider : un corps vide valide tous les messages déjà lus par l'instance.
                appeler("POST", f"{instance}/offsets", {}, type_contenu=V2)
    except KeyboardInterrupt:
        print("\nArrêt demandé")
    finally:
        # 5. Supprimer l'instance : ses partitions sont aussitôt redistribuées dans le groupe.
        try:
            appeler("DELETE", instance, type_contenu=V2)
            print(f"Instance {nom} supprimée")
        except ErreurRest as e:
            print(f"Suppression impossible : {e}")


if __name__ == "__main__":
    main()
