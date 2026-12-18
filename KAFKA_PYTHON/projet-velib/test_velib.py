#!/usr/bin/env python3
# Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Utilisation soumise à l'autorisation écrite de l'auteur.
"""
Projet Vélib - Tests des fonctions métier, sans cluster Kafka.

    python -m unittest -v test_velib
"""
import json
import unittest

from collecteur import Simulation, pour_avro
from commun import cle_station, est_vide, lire_station
from indicateurs import calculer
from moniteur import analyser


def station(numero=1001, velos=5, places=10, ville="lyon", statut="OPEN"):
    return {"number": numero, "contract_name": ville, "available_bikes": velos,
            "available_bike_stands": places - velos, "bike_stands": places, "status": statut,
            "name": f"{numero} - TEST", "address": "Test", "position": {"lat": 45.7, "lng": 4.8},
            "last_update": 1797580800000}


class TestVelib(unittest.TestCase):

    def test_cle(self):
        self.assertEqual(cle_station(station(ville="Lyon")), "lyon-1001")

    def test_lecture(self):
        self.assertEqual(lire_station(json.dumps(station()).encode())["number"], 1001)
        with self.assertRaises(ValueError):
            lire_station(b"pas du json")
        with self.assertRaises(ValueError):
            lire_station(b'{"number": 1}')

    def test_vide(self):
        self.assertTrue(est_vide(station(velos=0)))
        self.assertFalse(est_vide(station(velos=0, statut="CLOSED")))

    def test_moniteur(self):
        etat = {}
        self.assertEqual(analyser(etat, "lyon-1001", station(velos=2)), (None, None))
        self.assertEqual(analyser(etat, "lyon-1001", station(velos=0)), (-2, "vide"))
        self.assertEqual(analyser(etat, "lyon-1001", station(velos=0)), (None, None))
        self.assertEqual(analyser(etat, "lyon-1001", station(velos=3)), (3, "disponible"))

    def test_indicateurs(self):
        etat = {"lyon-1": station(1, 0, 10), "lyon-2": station(2, 5, 10), "toulouse-1": station(1, 4, 20, "toulouse")}
        villes = calculer(etat)
        self.assertEqual(villes["lyon"]["velos"], 5)
        self.assertEqual(villes["lyon"]["stations_vides"], 1)
        self.assertEqual(villes["lyon"]["taux_remplissage"], 0.25)
        self.assertEqual(villes["toulouse"]["stations"], 1)

    def test_simulation(self):
        sim = Simulation(graine=1)
        for _ in range(20):
            for s in sim.lire():
                self.assertEqual(s["available_bikes"] + s["available_bike_stands"], s["bike_stands"])
                self.assertGreaterEqual(s["available_bikes"], 0)

    def test_avro(self):
        enregistrement = pour_avro(station())
        self.assertEqual(enregistrement["latitude"], 45.7)
        self.assertEqual(enregistrement["last_update"], 1797580800000)


if __name__ == "__main__":
    unittest.main()
