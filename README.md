# Ateliers Apache Kafka — Formation de 4 jours

**Auteur : Dr. Ing. Maher HENI**

Ce dépôt rassemble les cahiers d'ateliers de la formation **Apache Kafka** (Kafka 4.x, mode KRaft). Vous y apprenez à installer un cluster, à manipuler topics, partitions et réplication, à développer des producers et des consumers fiables, à intégrer des bases de données avec Kafka Connect, à définir des contrats de données avec Schema Registry, à exposer Kafka en HTTP avec REST Proxy, à traiter des flux en continu, à superviser et à sécuriser un cluster, puis à réunir le tout dans un projet temps réel sur les stations de vélos JCDecaux.

> **Droits d'auteur** — © 2026 Dr. Ing. Maher HENI, tous droits réservés. **Toute modification, tout partage ou toute utilisation doit faire l'objet d'une autorisation écrite de l'auteur.** Voir [LICENCE.md](LICENCE.md).

Les ateliers existent en **deux versions équivalentes** : **Java** ou **Python**. Choisissez le langage qui correspond à votre contexte : le déroulé est le même.

**Public** : participants débutants à intermédiaires.

Les deux versions :

| Dossier | Langage du code | Outils |
| --- | --- | --- |
| [`KAFKA_JAVA/`](KAFKA_JAVA/) | Java | Java 17, Maven, kafka-clients 4.4.0 |
| [`KAFKA_PYTHON/`](KAFKA_PYTHON/) | Python | Python 3, confluent-kafka |

Chaque atelier suit la même structure :

1. **Objectifs**, prérequis et durée.
2. **Notions** : chaque terme est expliqué avant d'être utilisé.
3. **Partie A — Commandes natives** : les outils en ligne de commande de Kafka, guidés pas à pas, avec ce que vous devez observer.
4. **Partie B — Code** : le même mécanisme dans une application Java ou Python.
5. **Erreurs fréquentes**, résumé, questions de vérification et bonus.

La partie A est identique dans les deux versions ; seule la partie B change.

## Environnement

- Ubuntu 22.04 ou 24.04 (machine virtuelle, poste Linux ou WSL2), 8 Go de mémoire conseillés.
- Installation native de Kafka (atelier 1). Une **option Docker** est proposée dans chaque atelier.

## Programme

| Jour | Atelier | Chapitre du cours | Statut |
| --- | --- | --- | --- |
| 1 | Atelier 1 — Installation de Kafka 4.x en mode KRaft | 3 | Disponible |
| 1 | Atelier 2 — Topics, partitions, réplication et clés | 2, 3 | Disponible |
| 2 | Atelier 3 — Producers et acks | 2, 3, 4 | Disponible |
| 2 | Atelier 4 — Consumers, consumer groups et offsets | 2, 4 | Disponible |
| 3 | Atelier 5 — Kafka Connect et PostgreSQL en temps réel | 6 | Disponible |
| 3 | Atelier 6 — Schema Registry | 6 | Disponible |
| 3 | Atelier 7 — REST Proxy | 6 | Disponible |
| Complémentaire | Atelier 8 — Traitement de flux | 7 | Disponible |
| Complémentaire | Atelier 9 — Monitoring et consumer lag | 8 | Disponible |
| Complémentaire | Atelier 10 — Sécurité SASL_SSL et ACL | 10 | Disponible |
| 4 | Projet — Stations de vélos JCDecaux en temps réel | 11 | Disponible |

## Récupérer le dépôt

```bash
cd ~
git clone <URL-du-dépôt> kafka-ateliers
cd kafka-ateliers
```

Les énoncés supposent que le dépôt est cloné dans `~/kafka-ateliers`.

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur. Voir [LICENCE.md](LICENCE.md).*
