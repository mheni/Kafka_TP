#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 7 - Partie B.2 : administrer le cluster avec l'API v3 de REST Proxy.

    python admin_rest.py                          cluster, brokers, topics, groupes et lag
    python admin_rest.py creer <topic> <partitions>   crée un topic (RF = 3)
    python admin_rest.py supprimer <topic>        supprime un topic
"""
import sys

from rest_commun import ErreurRest, appeler, identifiant_cluster


def afficher(cid):
    print(f"Cluster : {cid}")

    # GET /v3/clusters/{id}/brokers
    for b in appeler("GET", f"/v3/clusters/{cid}/brokers")["data"]:
        print(f"  broker {b['broker_id']} : {b['host']}:{b['port']}")

    # GET /v3/clusters/{id}/topics (on masque les topics internes : __consumer_offsets...)
    print("\nTopics :")
    for t in appeler("GET", f"/v3/clusters/{cid}/topics")["data"]:
        if not t["is_internal"]:
            print(f"  {t['topic_name']:<40} {t['partitions_count']} partition(s), RF {t['replication_factor']}")

    # GET /v3/clusters/{id}/consumer-groups, puis le résumé du lag de chaque groupe
    print("\nGroupes de consumers :")
    for g in appeler("GET", f"/v3/clusters/{cid}/consumer-groups")["data"]:
        gid = g["consumer_group_id"]
        try:
            lag = appeler("GET", f"/v3/clusters/{cid}/consumer-groups/{gid}/lag-summary")
            detail = f"lag total {lag['total_lag']}, lag max {lag['max_lag']}"
        except ErreurRest:
            detail = "pas d'offsets validés"
        print(f"  {gid:<30} état {g['state']:<12} {detail}")


def creer(cid, topic, partitions):
    corps = {"topic_name": topic, "partitions_count": partitions, "replication_factor": 3,
             "configs": [{"name": "min.insync.replicas", "value": "2"}]}
    reponse = appeler("POST", f"/v3/clusters/{cid}/topics", corps)
    print(f"Topic {reponse['topic_name']} créé : {reponse['partitions_count']} partitions")


def main():
    try:
        cid = identifiant_cluster()
        if len(sys.argv) >= 4 and sys.argv[1] == "creer":
            creer(cid, sys.argv[2], int(sys.argv[3]))
        elif len(sys.argv) >= 3 and sys.argv[1] == "supprimer":
            appeler("DELETE", f"/v3/clusters/{cid}/topics/{sys.argv[2]}")
            print(f"Topic {sys.argv[2]} supprimé")
        else:
            afficher(cid)
    except ErreurRest as e:
        print(f"Refusé par REST Proxy : {e}")
        sys.exit(1)


if __name__ == "__main__":
    main()
