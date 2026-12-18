# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 7 - Fonctions communes pour dialoguer avec REST Proxy.

Aucune bibliothèque Kafka ici : seulement des requêtes HTTP, avec la
bibliothèque « requests ». C'est tout l'intérêt de REST Proxy.
"""
import os

import requests

REST_URL = os.getenv("REST_URL", "http://localhost:8082")
TOPIC = os.getenv("TOPIC", "commandes-rest")

# Types de contenu de l'API v2 (consumers)
V2 = "application/vnd.kafka.v2+json"            # corps des requêtes v2
V2_JSON = "application/vnd.kafka.json.v2+json"  # messages au format JSON


class ErreurRest(Exception):
    """Réponse HTTP en erreur (code 4xx ou 5xx) renvoyée par REST Proxy."""

    def __init__(self, reponse):
        self.statut = reponse.status_code
        try:
            corps = reponse.json()
            self.code = corps.get("error_code")
            self.message = corps.get("message")
        except ValueError:
            self.code, self.message = None, reponse.text
        super().__init__(f"HTTP {self.statut} (code {self.code}) : {self.message}")


def appeler(methode, chemin, corps=None, type_contenu="application/json", accept=None, **params):
    """Envoie une requête à REST Proxy et renvoie la réponse JSON (ou None si vide)."""
    entetes = {}
    if corps is not None or type_contenu != "application/json":
        entetes["Content-Type"] = type_contenu
    if accept:
        entetes["Accept"] = accept
    try:
        reponse = requests.request(methode, REST_URL + chemin, json=corps, headers=entetes,
                                   params=params or None, timeout=30)
    except requests.exceptions.ConnectionError:
        raise SystemExit(f"REST Proxy injoignable sur {REST_URL} : est-il démarré ?") from None
    if reponse.status_code >= 400:
        raise ErreurRest(reponse)
    return reponse.json() if reponse.content else None


def identifiant_cluster():
    """GET /v3/clusters : l'API v3 désigne toujours le cluster par son identifiant."""
    return appeler("GET", "/v3/clusters")["data"][0]["cluster_id"]
