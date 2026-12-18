# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 10 - Paramètres de connexion au cluster SÉCURISÉ.

L'utilisateur et son mot de passe viennent de variables d'environnement, jamais du code :
    KAFKA_USER=alice KAFKA_PASSWORD=alice-secret python producteur_securise.py
"""
import os
import sys

BOOTSTRAP = os.getenv("KAFKA_BOOTSTRAP", "localhost:9094,localhost:9194,localhost:9294")
TOPIC = "commandes-securisees"
GROUPE = "analytique"
CA = os.getenv("KAFKA_CA", os.path.expanduser("~/kafka-securite/certs/ca.crt"))


def utilisateur():
    u = os.getenv("KAFKA_USER")
    if not u:
        sys.exit("Indiquez l'utilisateur : KAFKA_USER=alice KAFKA_PASSWORD=... python ...")
    return u


def config_securite():
    """Propriétés communes à tous les clients : SASL_SSL + SCRAM-SHA-512."""
    return {
        "bootstrap.servers": BOOTSTRAP,
        # SASL_SSL : connexion chiffrée par TLS, puis authentification SASL
        "security.protocol": "SASL_SSL",
        "sasl.mechanism": "SCRAM-SHA-512",
        "sasl.username": utilisateur(),
        "sasl.password": os.getenv("KAFKA_PASSWORD", ""),
        # Certificat de la CA qui a signé celui des nœuds (format PEM, pour librdkafka)
        "ssl.ca.location": CA,
        # Vérifier que le nom du serveur figure dans son certificat (défaut : https)
        "ssl.endpoint.identification.algorithm": "https",
    }


# Codes d'erreur de librdkafka -> explication
EXPLICATIONS = {
    "_AUTHENTICATION": "AUTHENTIFICATION refusée : utilisateur inconnu ou mauvais mot de passe",
    "SASL_AUTHENTICATION_FAILED": "AUTHENTIFICATION refusée : utilisateur inconnu ou mauvais mot de passe",
    "_SSL": "TLS refusé : certificat du serveur non reconnu (ssl.ca.location ?)",
    "TOPIC_AUTHORIZATION_FAILED": "AUTORISATION refusée sur le topic : il manque une ACL",
    "GROUP_AUTHORIZATION_FAILED": "AUTORISATION refusée sur le groupe de consumers : il manque une ACL",
    "CLUSTER_AUTHORIZATION_FAILED": "AUTORISATION refusée sur le cluster : opération réservée",
}


def expliquer(erreur):
    """Explique en français une KafkaError de sécurité."""
    return EXPLICATIONS.get(erreur.name(), f"{erreur.name()} : {erreur.str()}")
