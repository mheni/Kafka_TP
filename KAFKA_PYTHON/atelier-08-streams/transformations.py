# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 8 - Les transformations, isolées du code Kafka.

Ces fonctions ne connaissent ni consumer ni producer : on peut les tester sans
cluster (voir test_transformations.py). C'est une bonne pratique, quel que soit
l'outil de traitement de flux.
"""
import json

SEUIL = 100.0   # une commande est "importante" à partir de 100 €
TVA = 0.20


def lire_commande(octets):
    """Décode une commande JSON. Renvoie None si le message est illisible."""
    try:
        commande = json.loads(octets)
        commande["montant"] = float(commande["montant"])   # "59" ou 59 -> 59.0
        return commande
    except (TypeError, ValueError, KeyError):
        return None


def transformer(commande):
    """Transformation sans état : garde les commandes importantes et ajoute le montant TTC.

    Renvoie la commande enrichie, ou None si elle doit être écartée.
    """
    if commande is None or commande["montant"] < SEUIL:
        return None
    enrichie = dict(commande)
    enrichie["montant_ttc"] = round(commande["montant"] * (1 + TVA), 2)
    return enrichie


def appliquer_commande(etat, client, commande):
    """Transformation avec état : met à jour les statistiques d'un client.

    etat : dictionnaire client -> {"nb": nombre de commandes, "total": montant cumulé}
    Renvoie les nouvelles statistiques du client.
    """
    stats = etat.get(client, {"nb": 0, "total": 0.0})
    nouvelles = {"nb": stats["nb"] + 1, "total": round(stats["total"] + commande["montant"], 2)}
    etat[client] = nouvelles
    return nouvelles
