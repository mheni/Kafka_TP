# Ateliers Apache Kafka — version Java

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](LICENCE.md)).

Chaque atelier est un dossier avec :

- `README.md` : l'énoncé complet (objectifs, notions, partie A commandes natives, partie B code Java) ;
- `scripts/` : les commandes natives prêtes à lancer ;
- `src/main/java/` : le code Java de la partie B ;
- `docker/` : l'option Docker, quand elle s'applique.

## Prérequis

```bash
sudo apt install -y openjdk-17-jdk maven
java -version     # 17 ou plus
mvn -version
```

## Organisation Maven

Le dossier `KAFKA_JAVA` est un projet Maven parent ; chaque atelier en est un module. Les versions (Java 17, Kafka 4.4.0) sont définies une seule fois dans le [`pom.xml`](pom.xml) parent.

```bash
# Compiler tous les ateliers
mvn -q compile

# Lancer la classe par défaut d'un atelier
mvn -q -pl atelier-01-installation exec:java

# Lancer une autre classe
mvn -q -pl atelier-01-installation exec:java -Dexec.mainClass=fr.formation.kafka.atelier01.PremierMessage
```

Par défaut, les programmes se connectent à `localhost:9092,localhost:9192,localhost:9292`. Pour changer : `KAFKA_BOOTSTRAP=hote:port mvn ...`.

## Ateliers

| Atelier | Dossier |
| --- | --- |
| 1 — Installation de Kafka 4.x en mode KRaft | [`atelier-01-installation`](atelier-01-installation/) |
| 2 — Topics, partitions, réplication et clés | [`atelier-02-topics`](atelier-02-topics/) |
| 3 — Producers et acks | [`atelier-03-producers`](atelier-03-producers/) |
| 4 — Consumers, consumer groups et offsets | [`atelier-04-consumers`](atelier-04-consumers/) |
| 5 — Kafka Connect et PostgreSQL en temps réel | [`atelier-05-connect`](atelier-05-connect/) |
| 6 — Schema Registry | [`atelier-06-schema-registry`](atelier-06-schema-registry/) |
| 7 — REST Proxy | [`atelier-07-rest-proxy`](atelier-07-rest-proxy/) |
| 8 — Traitement de flux avec Kafka Streams | [`atelier-08-streams`](atelier-08-streams/) |
| 9 — Monitoring et consumer lag (Prometheus, Grafana) | [`atelier-09-monitoring`](atelier-09-monitoring/) |
| 10 — Sécurité SASL_SSL, SCRAM et ACL | [`atelier-10-securite`](atelier-10-securite/) |
| **Projet** — Stations de vélos JCDecaux en temps réel | [`projet-velib`](projet-velib/) |

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur.*
