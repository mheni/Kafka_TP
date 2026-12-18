# Projet final — Les stations de vélos JCDecaux en temps réel

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](../LICENCE.md)).

| Durée | Niveau | Chapitre du cours | Version Java |
| --- | --- | --- | --- |
| 1 journée (8 jalons, de 30 min à 1 h 30 chacun) | Synthèse de la formation | Chapitre 11 : projet | Java 17 · kafka-clients et kafka-streams 4.4.0 · kafka-avro-serializer 8.4.0 |

Ce projet reprend le TP **« Créer votre première application KAFKA »** ([dépôt Kafka_TP](https://github.com/mheni/Kafka_TP) : `get-stations.py` et `monitor-stations.py`) et le fait évoluer, jalon après jalon, avec tout ce que vous avez vu dans les 10 ateliers.

## Objectifs

À la fin du projet, vous aurez construit une chaîne complète de traitement de données en temps réel :

1. Un **collecteur** qui interroge l'API JCDecaux et publie l'état des stations dans Kafka, de façon fiable.
2. Un **moniteur** qui suit l'évolution de chaque station, **passe à l'échelle** avec plusieurs instances, et détecte les stations vides.
3. Des **alertes**, découplées de la surveillance, et un topic pour les messages invalides (*dead letter topic*).
4. Un **contrat de données** Avro, et la copie en continu de l'état des stations dans **PostgreSQL** avec Kafka Connect.
5. Des **indicateurs par ville**, calculés en continu (avec Kafka Streams).
6. Un accès aux indicateurs par **REST Proxy**.
7. Un **tableau de bord** et des **alertes** dans Prometheus et Grafana.
8. (Facultatif) La même chaîne sur le cluster **sécurisé**, avec un compte et des droits minimaux par application.

## Ce qui change par rapport au TP

| Dans le TP | Dans le projet | Atelier |
| --- | --- | --- |
| `kafka-python`, clé d'API dans le code | `kafka-clients` et Kafka Streams, clé d'API dans une variable d'environnement | 3, 10 |
| ZooKeeper, 1 nœud, RF = 1 | KRaft, 3 nœuds, RF = 3, `min.insync.replicas=2` | 1, 2 |
| Un appel à l'API par seconde | Un appel par minute (l'API est mise à jour environ chaque minute), et seules les stations **modifiées** sont publiées | 3 |
| Clé : le numéro de station | Clé : `ville-numéro` (un numéro n'est unique que dans sa ville) | 2 |
| `acks` par défaut | `acks=all`, idempotence, compression `lz4` | 3 |
| `retention.ms=4000`, `segment.ms=2000` | Rétention 1 h, segments de 10 min. Des valeurs de quelques secondes surchargent les brokers, et Kafka 5.0 imposera `segment.ms` ≥ 1 minute | 2 |
| L'e-mail « station vide » est une idée | Topic `velib-stations-vides` et consumer d'alertes séparé | 4 |
| Un message invalide fait planter le consumer | Il part dans `velib-erreurs`, avec la cause dans les en-têtes | 4 |
| — | Avro, Schema Registry, Kafka Connect vers PostgreSQL, traitement de flux, REST Proxy, supervision, sécurité | 5 à 10 |

> **Paris n'est plus concerné** : le Vélib parisien n'est plus exploité par JCDecaux, il n'apparaît donc plus dans l'API. Utilisez par exemple **Lyon** (`lyon`), **Toulouse** (`toulouse`), **Nantes** (`nantes`), **Bruxelles** (`bruxelles`) ou **Dublin** (`dublin`). La liste à jour est donnée par l'API (`/vls/v1/contracts`).

## L'architecture

```
                  ┌──────────────┐ velib-stations (JSON, 10 partitions, clé ville-numéro)
 API JCDecaux ──► │  Collecteur  │──────────────┬──────────────────────┬─────────────────────────────┐
 (ou simulation)  └──────┬───────┘              ▼                      ▼                             │
                         │              ┌──────────────┐       ┌───────────────┐                     │
                         │ --avro       │  Moniteur ×N │       │  Indicateurs  │                     │
                         ▼              └──┬────────┬──┘       └───────┬───────┘                     │
            velib-stations-avro            │        │                  ▼                             │
            (Schema Registry)              │        ▼        velib-indicateurs-villes ──► REST Proxy │
                         │                 │   velib-stations-vides ──► Alertes        (compacté)    │
                         ▼                 ▼                                                         │
            Kafka Connect (JDBC sink)  velib-erreurs ◄───────────────────────────────────────────────┘
                         │             (messages invalides)
                         ▼
            PostgreSQL : table velib_etat ──► Grafana ◄── Prometheus ◄── exporteurs JMX et de lag
```

| Topic | Partitions | Configuration | Contenu |
| --- | --- | --- | --- |
| `velib-stations` | 10 | rétention 1 h | État de chaque station, en JSON, clé `ville-numéro` |
| `velib-stations-avro` | 10 | rétention 1 h | Le même état, en Avro (jalon 4) |
| `velib-stations-vides` | 3 | rétention 7 jours | Événements `vide` / `disponible` |
| `velib-indicateurs-villes` | 3 | compacté | Indicateurs par ville, clé : la ville |
| `velib-erreurs` | 1 | rétention 7 jours | Messages invalides, avec leur cause dans les en-têtes |

## Prérequis

- Les **ateliers 1 à 4** pour les jalons 0 à 3 ; les ateliers 5 à 10 pour les jalons suivants (indiqués au début de chacun).
- Une **clé d'API JCDecaux**, gratuite : créez un compte sur le site développeur de JCDecaux (https://developer.jcdecaux.com). **Sans clé ou sans Internet**, le collecteur a un **mode simulation**, qui fait évoluer 35 stations fictives de Lyon et Toulouse (fichier `donnees/stations-exemple.json`).

Dans chaque terminal :

```bash
export BS=localhost:9092,localhost:9192,localhost:9292
  export REGISTRY_URL=http://localhost:8081 REST_URL=http://localhost:8082 CONNECT_URL=http://localhost:8083
cd ~/kafka-ateliers/KAFKA_JAVA/projet-velib
# Raccourci : velib <Classe> [arguments]  lance une classe du projet avec Maven
velib() { mvn -q compile exec:java -Dexec.mainClass="fr.formation.kafka.projet.$1" -Dexec.args="${*:2}"; }
```

Le module se compile seul, depuis son dossier (Maven trouve le `pom.xml` parent dans le dossier du dessus). Vérifiez d'abord la topologie Kafka Streams, sans cluster :

```bash
mvn -q test
```

| Classe | Jalon | Rôle |
| --- | --- | --- |
| `Commun` | — | Connexion (avec ou sans sécurité), noms des topics, lecture et validation d'une station |
| `Collecteur` | 1, 4 | API JCDecaux ou simulation → `velib-stations` (et `velib-stations-avro`) |
| `Moniteur` | 2, 3 | Variations, événements de stations vides, messages invalides |
| `Alertes` | 3 | Alertes à partir de `velib-stations-vides` |
| `IndicateursVilles` | 5 | Indicateurs par ville avec Kafka Streams → `velib-indicateurs-villes` |
| `IndicateursVillesTest` | — | Test de la topologie avec `TopologyTestDriver` |

Les données de simulation et le schéma Avro sont aussi copiés dans `src/main/resources/`, pour être lus sur le classpath.

**Contenu du dossier** :

| Dossier | Contenu |
| --- | --- |
| [`scripts/`](scripts/) | Création des topics, connecteur JDBC, base PostgreSQL, supervision, nettoyage. |
| [`donnees/`](donnees/) | Les stations du mode simulation. |
| [`schemas/`](schemas/) | Le schéma Avro `EtatStation`. |
| [`sql/`](sql/) | La base `velib` et la table `velib_etat`. |
| [`connect/`](connect/) | La configuration du connecteur vers PostgreSQL. |
| [`monitoring/`](monitoring/) | Alertes Prometheus, tableau de bord et source de données Grafana. |
| [`securite/`](securite/) | Comptes et ACL du projet (jalon 8). |

> **Pour le formateur** : le code de ce dossier est une **solution de référence**. Les participants peuvent écrire leurs propres programmes à partir de ceux des ateliers, en suivant les jalons, puis comparer. Pour leur distribuer l'énoncé seul, retirez les fichiers de code et gardez ce README, `scripts/`, `donnees/`, `schemas/`, `sql/`, `connect/`, `monitoring/` et `securite/`.

---

## Jalon 0 — Préparer (30 min)

**Testez votre clé d'API** (remplacez `VOTRE_CLE`) :

```bash
export JCDECAUX_API_KEY=VOTRE_CLE
curl -s "https://api.jcdecaux.com/vls/v1/contracts?apiKey=$JCDECAUX_API_KEY" | jq -r '.[].name' | sort | head -30
curl -s "https://api.jcdecaux.com/vls/v1/stations?contract=lyon&apiKey=$JCDECAUX_API_KEY" | jq '.[0]'
```

**Ce que vous devez voir** : la liste des villes, puis une station au format du TP : `number`, `contract_name`, `name`, `address`, `position`, `bike_stands`, `available_bikes`, `available_bike_stands`, `status`, `last_update`.

> La clé d'API est un **secret** : elle ne doit jamais être écrite dans le code ni publiée sur GitHub. Ajoutez la ligne `export JCDECAUX_API_KEY=...` à un fichier local, non versionné, et chargez-le avec `source`.

**Créez les topics** :

```bash
cat scripts/01_creer_topics.sh
./scripts/01_creer_topics.sh
```

**Questions** :

1. Pourquoi 10 partitions pour `velib-stations` ? Combien d'instances du moniteur pourront travailler en parallèle ?
2. Pourquoi `velib-indicateurs-villes` est-il compacté, et pas `velib-stations` ? (Indice : que veut-on garder, l'historique ou le dernier état ?)

---

## Jalon 1 — Le collecteur (45 min) · ateliers 2 et 3

Le collecteur reprend `get-stations.py` du TP, avec ces améliorations (classe `Collecteur`) :

| Élément | Rôle |
| --- | --- |
| `System.getenv("JCDECAUX_API_KEY")` | La clé d'API vient de l'environnement, jamais du code. |
| `HttpClient` | Le client HTTP du JDK (atelier 7), avec des délais maximaux. |
| `Commun.cle(station)` | La clé `ville-numéro`, par exemple `lyon-1001`. |
| `derniers.put(cle, miseAJour)` | Une station inchangée depuis le dernier appel n'est pas republiée. |
| `acks=all`, `enable.idempotence`, `compression.type=lz4`, `linger.ms=20` | Fiabilité et débit (atelier 3). |
| `try` autour de l'appel à l'API | Une panne de l'API ne fait pas planter le collecteur : nouvel essai au cycle suivant. |
| Classe `Simulation` | Fait évoluer les stations du fichier `donnees/stations-exemple.json`. |

**Lancez-le** (mode simulation, ou avec votre clé) :

```bash
velib Collecteur --simulation
# ou :
JCDECAUX_CONTRACT=lyon velib Collecteur
```

**Ce que vous devez voir** : à chaque cycle, une ligne comme `14:05:00 35 stations lues, 35 publiées (changées), 0 invalides`. Au premier cycle, toutes les stations sont publiées ; ensuite, seulement celles qui ont changé (`last_update` différent).

**Vérifiez dans Kafka** :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic velib-stations \
  --formatter-property print.key=true --formatter-property print.partition=true --max-messages 10
kafka-get-offsets.sh --bootstrap-server $BS --topic velib-stations
```

**Ce que vous devez voir** : des clés comme `lyon-1001`, et toutes les partitions de 0 à 9 utilisées. Relancez la première commande un peu plus tard : une même clé est **toujours** dans la même partition.

**Questions** :

1. Que se passerait-il, pour le moniteur, si le collecteur n'utilisait pas de clé (version initiale du TP) ?
2. Le collecteur ne publie que les stations modifiées. Quel est l'avantage ? Quel est le risque pour un consumer qui démarre plus tard ? (Indice : la rétention est d'une heure.)
3. Arrêtez un nœud Kafka (`07_arreter_noeud.sh 3`, atelier 1) pendant la collecte : le collecteur continue-t-il ? Et avec deux nœuds arrêtés ? Expliquez avec `acks=all` et `min.insync.replicas=2`.

---

## Jalon 2 — Le moniteur et le passage à l'échelle (45 min) · atelier 4

Le moniteur reprend `monitor-stations.py` du TP (classe `Moniteur`). La logique est isolée dans la méthode `analyser(etat, cle, station)` : elle compare la station à son état précédent et renvoie la variation de vélos et l'éventuel événement (`vide`, `disponible`), dans un `record Analyse`.

| Élément | Rôle |
| --- | --- |
| `poll()` puis `commitSync()` | Traitement par lots, offsets validés après traitement (au moins une fois). |
| `ConsumerRebalanceListener` | Affiche les partitions reçues à chaque rééquilibrage. |
| `etat` | Le dernier état de chaque station, **pour les partitions de cette instance seulement**. |
| `RecordHeader` | La cause d'une erreur et l'origine du message, dans les en-têtes du message envoyé à `velib-erreurs`. |

**Lancez un moniteur** (le collecteur tourne dans un autre terminal) :

```bash
velib Moniteur
```

**Ce que vous devez voir** : `[rééquilibrage] partitions reçues : [0, 1, ..., 9]`, puis, à chaque cycle du collecteur, des lignes comme celles du TP : `-2 Place Bellecour (lyon)`, `+1 Capitole (toulouse)`.

**Passez à l'échelle** : lancez un deuxième, puis un troisième moniteur, dans d'autres terminaux.

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group velib-monitor-stations --members --verbose
```

**Ce que vous devez voir** : à chaque nouvelle instance, un rééquilibrage ; les 10 partitions sont réparties (par exemple 4, 3 et 3). Chaque station n'apparaît que dans **un seul** terminal : c'est le problème décrit dans le TP (« les deux consumers sont susceptibles de recevoir les messages qui concernent une même station »), résolu par la clé.

**Questions** :

1. Arrêtez un moniteur. Ses partitions sont reprises par les autres : pourquoi les premières variations affichées pour ces stations sont-elles absentes ? (Indice : l'état est en mémoire.)
2. Combien de moniteurs au maximum peuvent recevoir des messages ? Vérifiez en lançant le 11e.
3. Le moniteur démarre avec `auto.offset.reset=latest`. Que changerait `earliest` ?

---

## Jalon 3 — Stations vides, alertes et messages invalides (45 min) · atelier 4

Le TP le suggérait : envoyer un e-mail dans le moniteur le ralentirait. Le moniteur publie donc un **événement** dans `velib-stations-vides`, et un consumer séparé s'occupe des alertes.

**Lancez le consumer d'alertes** :

```bash
velib Alertes
```

**Ce que vous devez voir** : des lignes `ALERTE : plus aucun vélo à 1004 - PLACE DES TERREAUX (lyon)`, puis `Fin d'alerte` quand des vélos reviennent. Elles sont aussi ajoutées au fichier `alertes-velib.log`.

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic velib-stations-vides --from-beginning \
  --formatter-property print.key=true --timeout-ms 5000
```

**Les messages invalides** : envoyez un message incorrect dans `velib-stations`, comme le ferait un collecteur bogué :

```bash
echo 'lyon-9999|{"number": 9999, "contract_name": "lyon"}' | kafka-console-producer.sh --bootstrap-server $BS \
  --topic velib-stations --reader-property parse.key=true --reader-property 'key.separator=|'
kafka-console-consumer.sh --bootstrap-server $BS --topic velib-erreurs --from-beginning \
  --formatter-property print.headers=true --formatter-property print.key=true --timeout-ms 5000
```

**Ce que vous devez voir** : le moniteur ne plante pas ; le message est dans `velib-erreurs`, avec les en-têtes `erreur:champs manquants...` (ou `champ manquant`) et `origine:velib-stations/<partition>/<offset>`.

**Questions** :

1. Pourquoi le moniteur valide-t-il ses offsets **après** avoir écrit les événements ? Que se passe-t-il en cas de plantage entre les deux ?
2. Le consumer d'alertes est arrêté pendant 10 minutes. Les alertes sont-elles perdues ?

---

## Jalon 4 — Avro, Kafka Connect et PostgreSQL (1 h 30) · ateliers 5 et 6

**Prérequis** : PostgreSQL et le worker Kafka Connect (atelier 5), Schema Registry et le convertisseur Avro pour Connect (atelier 6, étapes 2 et 8).

**1. Le contrat de données** : lisez `schemas/etat-station.avsc`. Le schéma `EtatStation` aplatit la position (`latitude`, `longitude`) et déclare `last_update` comme une date (`timestamp-millis`).

**2. Publiez aussi en Avro** : arrêtez le collecteur et relancez-le avec l'option `--avro` :

```bash
velib Collecteur --simulation --avro      # ou sans --simulation, avec votre clé
curl -s $REGISTRY_URL/subjects | jq
```

**Ce que vous devez voir** : le sujet `velib-stations-avro-value`, enregistré automatiquement par le collecteur.

**3. La base de données et le connecteur** :

```bash
./scripts/02_installer_jdbc_sink.sh
# redémarrez le worker Kafka Connect (scripts 05 puis 04 de l'atelier 5)
./scripts/03_creer_base_velib.sh
cat connect/velib-postgres-sink.json
./scripts/04_deployer_connecteur.sh
```

| Réglage du connecteur | Rôle |
| --- | --- |
| `connector.class=io.debezium.connector.jdbc.JdbcSinkConnector` | Le connecteur **sink** de Debezium : il écrit un topic dans une table. |
| `insert.mode=upsert` | Insère la station si elle est nouvelle, sinon met sa ligne à jour : la table contient **une ligne par station**. |
| `primary.key.mode=record_value`, `primary.key.fields=contract_name,number` | La clé primaire est prise dans la valeur du message. |
| `schema.evolution=basic` | Si le schéma Avro gagne un champ, le connecteur ajoute la colonne. |
| `value.converter=...AvroConverter` | Les messages sont décodés avec Schema Registry : le connecteur connaît les types de chaque champ. |
| `errors.deadletterqueue.topic.name=velib-erreurs` | Un message impossible à écrire part dans `velib-erreurs` au lieu de bloquer le connecteur. |

**4. Interrogez la base** :

```bash
export PSQL_VELIB="host=localhost dbname=velib user=velib_lecteur password=lecteur_mdp"
psql "$PSQL_VELIB" -c "SELECT contract_name, count(*), sum(available_bikes) AS velos FROM velib_etat GROUP BY 1;"
psql "$PSQL_VELIB" -c "SELECT name, available_bikes, last_update FROM velib_etat ORDER BY last_update DESC LIMIT 5;"
```

**Ce que vous devez voir** : une ligne par station, et des `last_update` qui avancent à chaque cycle du collecteur. La base est une **vue à jour** du flux, sans une ligne de code d'accès à la base.

**Questions** :

1. Pourquoi faut-il Avro (ou un autre format avec schéma) pour ce connecteur, alors que le JSON de `velib-stations` suffit aux autres programmes ?
2. **Évolution du schéma** : l'API JCDecaux v3 distingue vélos mécaniques et électriques. Ajoutez au schéma un champ `electrical_bikes` de type `int` avec la valeur par défaut `0`, et faites-le remplir par le collecteur (avec 0 en simulation). Le schéma est-il accepté par Schema Registry ? Que devient la table `velib_etat` ?

---

## Jalon 5 — Les indicateurs par ville (1 h) · atelier 8

La classe `IndicateursVilles` est une application Kafka Streams :

```java
KTable<String, String> stations = builder.table("velib-stations", ...);        // dernier état de chaque station
stations.groupBy((cle, station) -> KeyValue.pair(ville(station), station), ...) // regrouper par ville
        .aggregate(() -> ZERO,
                   (ville, station, cumul) -> modifier(cumul, station, +1),   // adder : ajoute la nouvelle valeur
                   (ville, station, cumul) -> modifier(cumul, station, -1),   // subtractor : retire l'ancienne
                   Materialized.as("indicateurs-par-ville"))
        .toStream().to("velib-indicateurs-villes", ...);
```

| Notion | Explication |
| --- | --- |
| `builder.table(...)` | Le topic est lu comme une **table** : pour chaque station, seule la dernière valeur compte. |
| `groupBy` sur une KTable | Change la clé (la station devient la ville) : Kafka Streams crée un topic de repartition. |
| *adder* et *subtractor* | Quand une station change, Kafka Streams **retire** son ancienne valeur des indicateurs de la ville, puis **ajoute** la nouvelle : les totaux restent exacts, sans double comptage. Le test `IndicateursVillesTest` le vérifie. |
| `exactly_once_v2` | Chaque mise à jour est comptée exactement une fois. |
| `commit.interval.ms=10000` | Les indicateurs sont publiés au plus toutes les 10 secondes : le cache regroupe les mises à jour d'une même ville. |

**Lancez-le**, puis lisez le résultat :

```bash
velib IndicateursVilles
kafka-console-consumer.sh --bootstrap-server $BS --topic velib-indicateurs-villes --from-beginning \
  --formatter-property print.key=true
```

**Ce que vous devez voir** : pour chaque ville, régulièrement, une ligne comme
`lyon	{"stations":20,"velos":187,"places_libres":213,"emplacements":400,"stations_vides":2,"taux_remplissage":0.468}`.

**Questions** :

1. Vérifiez un indicateur avec PostgreSQL (jalon 4) : `SELECT sum(available_bikes) FROM velib_etat WHERE contract_name = 'lyon';`. Les valeurs concordent-elles ? Pourquoi peuvent-elles différer de quelques vélos pendant quelques secondes ?
2. Ajoutez un indicateur : le nombre de stations **pleines** (aucune place libre).
3. (Avancé) Calculez le nombre de **locations** par ville et par tranche de 5 minutes : une baisse du nombre de vélos d'une station correspond à des locations. Quel type de traitement faut-il (sans état, avec état, par fenêtre) ?

---

## Jalon 6 — Les indicateurs par REST Proxy (30 min) · atelier 7

Une application web veut afficher les indicateurs sans bibliothèque Kafka. Démarrez REST Proxy (atelier 7), puis lisez le topic des indicateurs en HTTP.

Les clés et valeurs ne sont pas du JSON encodé à la manière de REST Proxy : on lit au format **binaire** (octets en base64), puis on décode avec `jq`.

```bash
export V2="Content-Type: application/vnd.kafka.v2+json"
curl -s -X POST -H "$V2" --data '{"name": "web-1", "format": "binary", "auto.offset.reset": "earliest"}' \
  $REST_URL/consumers/velib-web > /dev/null
curl -s -X POST -H "$V2" --data '{"topics": ["velib-indicateurs-villes"]}' \
  $REST_URL/consumers/velib-web/instances/web-1/subscription
for essai in 1 2; do
  curl -s -H "Accept: application/vnd.kafka.binary.v2+json" $REST_URL/consumers/velib-web/instances/web-1/records \
    | jq -r '.[] | (.key | @base64d) + " -> " + (.value | @base64d)'
done
curl -s -X DELETE -H "$V2" $REST_URL/consumers/velib-web/instances/web-1
```

**Ce que vous devez voir** : les indicateurs de chaque ville, décodés. `@base64d` est le filtre de `jq` qui décode le base64.

**Questions** :

1. Avec l'API v3, affichez le lag du groupe `velib-monitor-stations` (atelier 7, étape 8).
2. Pour une application web qui veut seulement le **dernier** indicateur de chaque ville, pourquoi la base PostgreSQL, ou un service qui garde l'état en mémoire, conviendrait-elle mieux qu'un consumer REST ?

---

## Jalon 7 — La supervision (45 min) · atelier 9

**Prérequis** : exporteur JMX sur les nœuds, Prometheus, Grafana et l'exporteur de lag de l'atelier 9 démarrés.

```bash
cat monitoring/alertes-velib.yml
./scripts/05_activer_supervision.sh
```

Le script ajoute à Prometheus les alertes du projet, et à Grafana une source de données **PostgreSQL** (base `velib`, compte en lecture seule) et le tableau de bord **Vélib - Stations en temps réel (projet)**.

| Alerte | Condition |
| --- | --- |
| `CollecteurVelibSilencieux` | Aucun message dans `velib-stations` depuis 5 minutes |
| `RetardTraitementVelib` | Plus de 500 messages de retard pour un groupe `velib-*` |
| `ErreursVelib` | Des messages invalides dans `velib-erreurs` en 10 minutes |

**Ce que vous devez voir** dans Grafana : le nombre de stations suivies, les vélos disponibles, les stations vides (lus dans PostgreSQL), le remplissage par ville, la liste des stations vides, le débit des topics `velib-*` et le lag des groupes (lus dans Prometheus).

**À vous** :

1. Arrêtez le collecteur : au bout de 5 minutes, l'alerte `CollecteurVelibSilencieux` passe à *firing*. Relancez-le.
2. Ralentissez artificiellement le moniteur (par exemple une pause de 50 ms par message) : observez le lag, puis faites-le baisser en lançant d'autres instances.
3. Ajoutez au tableau de bord un panneau **Carte** (*Geomap*) des stations, avec la requête `SELECT latitude, longitude, name, available_bikes FROM velib_etat`.

---

## Jalon 8 (facultatif) — La sécurité (1 h) · atelier 10

**Prérequis** : le cluster sécurisé de l'atelier 10 démarré.

**1. Les topics et les comptes** :

```bash
export BS=localhost:9094,localhost:9194,localhost:9294
export KAFKA_COMMAND_CONFIG=~/kafka-securite/clients/admin.properties
./scripts/01_creer_topics.sh
cat securite/acl-velib.sh
./securite/acl-velib.sh
```

Chaque application a son compte et ses droits **minimaux** :

| Compte | Droits |
| --- | --- |
| `velib-collecteur` | Écrire dans `velib-stations`, `velib-stations-avro`, `velib-erreurs` |
| `velib-moniteur` | Lire `velib-stations` (groupe `velib-monitor-stations`), écrire dans `velib-stations-vides` et `velib-erreurs` |
| `velib-alertes` | Lire `velib-stations-vides` (groupe `velib-alertes`) |
| `velib-indicateurs` | Lire `velib-stations`, écrire dans `velib-indicateurs-villes`, et pour Kafka Streams : ses topics internes et ses identifiants transactionnels (préfixe `velib-indicateurs-streams`) |

**2. Lancez les programmes avec leur compte** : le code n'a pas à changer, car la connexion sécurisée est activée dès que `KAFKA_USER` est défini.

```bash
export KAFKA_BOOTSTRAP=localhost:9094,localhost:9194,localhost:9294
KAFKA_USER=velib-collecteur KAFKA_PASSWORD=collecteur-secret velib Collecteur --simulation
KAFKA_USER=velib-moniteur   KAFKA_PASSWORD=moniteur-secret   velib Moniteur
```

**Questions** :

1. Lancez le moniteur avec le compte du collecteur : quelle erreur obtenez-vous, et pourquoi ?
2. Le jalon 4 utilise Schema Registry et Kafka Connect : quels comptes et quelles ACL leur faudrait-il ? (Indice : Connect a besoin de ses topics internes et du groupe `connect-velib-postgres`.)

---

## Livrables et grille d'évaluation

| Jalon | Livrable | Critère de réussite |
| --- | --- | --- |
| 0 | Topics créés | `kafka-topics.sh --describe` : partitions, RF = 3, configurations |
| 1 | Collecteur | Clé `ville-numéro`, `acks=all`, idempotence, clé d'API hors du code, seules les stations modifiées publiées |
| 2 | Moniteur | 3 instances, partitions réparties, chaque station dans un seul terminal |
| 3 | Alertes et erreurs | Événements dans `velib-stations-vides`, message invalide dans `velib-erreurs` sans arrêt du moniteur |
| 4 | Avro et PostgreSQL | Sujet dans Schema Registry, table `velib_etat` à jour, une évolution de schéma réussie |
| 5 | Indicateurs | Topic compacté à jour, cohérent avec PostgreSQL |
| 6 | REST Proxy | Indicateurs lus en HTTP |
| 7 | Supervision | Tableau de bord complet, alerte `CollecteurVelibSilencieux` déclenchée puis éteinte |
| 8 | Sécurité | Chaîne fonctionnelle sur le cluster sécurisé, un refus d'autorisation expliqué |

**Soutenance** (10 minutes par groupe) : présenter l'architecture, montrer le tableau de bord, provoquer une panne (un nœud Kafka, un moniteur, le collecteur) et expliquer ce que l'on observe.

---

## Erreurs fréquentes

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| `HTTP 403` ou `401` de l'API JCDecaux | Clé d'API absente ou invalide. | Vérifiez `echo $JCDECAUX_API_KEY` et testez avec `curl` (jalon 0). |
| `HTTP 404` de l'API | Nom de ville inconnu (`JCDECAUX_CONTRACT`). | Liste des villes : `/vls/v1/contracts`. |
| Le collecteur publie 0 station à chaque cycle | Normal entre deux mises à jour de l'API (environ une par minute). | Patientez, ou utilisez `--simulation`. |
| Une station s'affiche dans deux moniteurs | Messages sans clé (ancien collecteur), ou partitions ajoutées pendant le test. | Utilisez la clé `ville-numéro` ; ne changez pas le nombre de partitions en cours de route. |
| Le moniteur n'affiche rien au démarrage | `auto.offset.reset=latest` : il attend les nouveaux messages. | Attendez le prochain cycle du collecteur. |
| Le connecteur est en `FAILED` | Base `velib` absente, convertisseur Avro manquant, ou Schema Registry arrêté. | `curl $CONNECT_URL/connectors/velib-postgres/status \| jq` : la trace indique la cause. |
| La table `velib_etat` reste vide | Le collecteur ne tourne pas avec `--avro`. | Relancez-le avec `--avro` ; vérifiez le topic `velib-stations-avro`. |
| Grafana : « No data » dans les panneaux PostgreSQL | Source de données absente ou mot de passe incorrect. | *Connections > Data sources > Velib PostgreSQL > Test*. |
| `TopicAuthorizationException` (jalon 8) | Compte sans ACL sur ce topic, ou mauvais compte. | `kafka-acls.sh --list --principal User:<compte>`. |

---

## Résumé : ce que le projet mobilise

| Notion | Où dans le projet |
| --- | --- |
| Topics, partitions, réplication, clés | 10 partitions, RF = 3, clé `ville-numéro` |
| Producer fiable | `acks=all`, idempotence, compression, publication des seules modifications |
| Consumer groups, offsets | Moniteur à plusieurs instances, validation après traitement |
| Rétention et compaction | `velib-stations` (1 h) et `velib-indicateurs-villes` (compacté) |
| Dead letter topic | `velib-erreurs` |
| Schema Registry, Avro | `EtatStation`, évolution compatible |
| Kafka Connect | JDBC sink vers PostgreSQL, en upsert |
| Traitement de flux | Indicateurs par ville |
| REST Proxy | Lecture des indicateurs en HTTP |
| Supervision | Prometheus, Grafana, lag, alertes |
| Sécurité | Un compte et des ACL minimales par application |

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur.*
