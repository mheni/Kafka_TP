#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Atelier 8 - Tests des transformations, sans cluster Kafka.

    python -m unittest -v test_transformations
"""
import unittest

from transformations import appliquer_commande, lire_commande, transformer


class TestTransformations(unittest.TestCase):

    def test_commande_illisible(self):
        self.assertIsNone(lire_commande(b"ceci n'est pas du JSON"))
        self.assertIsNone(lire_commande(b'{"id": 1, "client": "alice"}'))   # pas de montant
        self.assertIsNone(lire_commande(b'{"id": 1, "montant": "cher"}'))   # montant invalide

    def test_petite_commande_ecartee(self):
        commande = lire_commande(b'{"id": 1, "client": "alice", "produit": "Pompe", "montant": 15.0}')
        self.assertIsNone(transformer(commande))

    def test_grosse_commande_enrichie(self):
        commande = lire_commande('{"id": 2, "client": "bruno", "produit": "Vélo", "montant": 349.9}'.encode())
        resultat = transformer(commande)
        self.assertEqual(resultat["montant_ttc"], 419.88)
        self.assertNotIn("montant_ttc", commande)   # l'original n'est pas modifié

    def test_statistiques(self):
        etat = {}
        appliquer_commande(etat, "alice", {"montant": 15.0})
        stats = appliquer_commande(etat, "alice", {"montant": 59.0})
        appliquer_commande(etat, "bruno", {"montant": 24.5})
        self.assertEqual(stats, {"nb": 2, "total": 74.0})
        self.assertEqual(etat["bruno"], {"nb": 1, "total": 24.5})


if __name__ == "__main__":
    unittest.main()
