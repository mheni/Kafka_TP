# Atelier 9 — Monitoring et consumer lag

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](../LICENCE.md)).

| Durée | Niveau | Chapitre du cours | Version Java |
| --- | --- | --- | --- |
| 3 h (2 h de commandes et d'installation + 1 h de code) | Intermédiaire (atelier complémentaire) | Chapitre 8 : supervision, métriques JMX, consumer lag | Java 17 · kafka-clients 4.4.0 · Prometheus 3.13 LTS · Grafana |

## Objectifs

À la fin de cet atelier, vous saurez :

1. Vérifier la **santé d'un cluster** avec les outils natifs : quorum, partitions sous-répliquées ou hors ligne, retard des groupes.
2. Expliquer ce que sont les **métriques JMX** de Kafka, et lesquelles surveiller en priorité.
3. Publier ces métriques pour **Prometheus** avec l'exporteur JMX, en faisant un **redémarrage roulant** du cluster, sans interruption de service.
4. Interroger Prometheus en **PromQL** et définir des **alertes**.
5. Visualiser le cluster dans un tableau de bord **Grafana**.
6. Mesurer le **consumer lag**, le publier dans Prometheus avec un programme Java, et le faire baisser en ajoutant des consumers.

## Prérequis

- **Ateliers 1 à 4 terminés** : cluster démarré, notions de groupe et d'offset.
- Environ 1,5 Go de mémoire libre en plus du cluster (Prometheus et Grafana), et un accès `sudo` pour installer Grafana.
- Un navigateur web sur la machine (pour Prometheus et Grafana).
- Dans chaque terminal :

  ```bash
  export BS=localhost:9092,localhost:9192,localhost:9292
  cd ~/kafka-ateliers/KAFKA_JAVA/atelier-09-monitoring
  ```

**Contenu du dossier** :

| Dossier | Contenu |
| --- | --- |
| [`scripts/`](scripts/) | Installation de l'exporteur JMX, redémarrage roulant, installation et démarrage de Prometheus et Grafana, générateur de charge. |
| [`config/`](config/) | Règles de l'exporteur JMX, configuration de Prometheus et règles d'alerte. |
| [`grafana/`](grafana/) | Configuration automatique de Grafana et tableau de bord Kafka. |
| [`docker/`](docker/) | Option Docker : Prometheus et Grafana en conteneurs. |

## Déroulé

| Partie | Contenu | Durée |
| --- | --- | --- |
| Notions | Métriques, JMX, Prometheus, Grafana, lag | 15 min |
| Partie A | Commandes natives et installation, en 8 étapes | 1 h 45 |
| Partie B | Code Java : un exporteur de lag et un consumer lent | 1 h |
| Fin | Erreurs fréquentes, résumé, questions, bonus | — |

---

## Les notions à connaître

| Notion | Explication |
| --- | --- |
| **Supervision** (*monitoring*) | Mesurer en continu l'état d'un système pour détecter un problème **avant** les utilisateurs, et comprendre ce qui s'est passé après un incident. |
| **Métrique** | Une valeur numérique mesurée dans le temps : messages reçus, mémoire utilisée, partitions sous-répliquées… |
| **Compteur** (*counter*) | Une métrique qui ne fait qu'augmenter (nombre total de messages reçus). On s'intéresse à sa **vitesse** d'augmentation : messages **par seconde**. |
| **Jauge** (*gauge*) | Une métrique qui monte et descend (mémoire utilisée, nombre de partitions sous-répliquées, lag). |
| **JMX** | *Java Management Extensions* : le mécanisme standard de Java pour publier des métriques. Kafka publie des centaines de métriques JMX, appelées **MBeans**, par exemple `kafka.server:type=ReplicaManager,name=UnderReplicatedPartitions`. |
| **Exporteur JMX** | Un agent Java chargé au démarrage de Kafka, qui lit les MBeans et les publie sur une page web au format de Prometheus (`http://localhost:7071/metrics`). |
| **Prometheus** | Une base de données de séries temporelles. Elle **interroge** (*scrape*) régulièrement les exporteurs, stocke les valeurs, et évalue des règles d'**alerte**. |
| **PromQL** | Le langage de requête de Prometheus : `rate(...)` pour une vitesse, `sum by (topic) (...)` pour regrouper. |
| **Grafana** | Un outil de **tableaux de bord** : il interroge Prometheus et affiche des graphiques. |
| **Consumer lag** | Le retard d'un groupe : `offset de fin de la partition - offset validé par le groupe`, soit le nombre de messages écrits mais pas encore traités. C'est l'indicateur le plus important côté applications. |
| **Redémarrage roulant** (*rolling restart*) | Redémarrer les nœuds **un par un**, en attendant que tout soit revenu à la normale avant de passer au suivant : le cluster reste disponible. |

### Les métriques à surveiller en priorité

| Métrique | Valeur normale | Signification d'un écart |
| --- | --- | --- |
| Nœuds joignables | 3 | Un nœud est arrêté ou planté. |
| `ActiveControllerCount` (somme sur les nœuds) | 1 | 0 : pas de contrôleur, le cluster ne peut plus changer d'état. |
| `UnderReplicatedPartitions` | 0 | Un réplica est en retard ou absent : un nœud est arrêté, lent ou saturé. |
| `UnderMinIsrPartitionCount` | 0 | Moins de `min.insync.replicas` réplicas à jour : les écritures `acks=all` sont refusées. |
| `OfflinePartitionsCount` | 0 | Des partitions n'ont plus de leader : ni lecture ni écriture possible. |
| Débit entrant / sortant | Stable | Une chute brutale signale souvent un problème chez les producers. |
| Temps de traitement des requêtes `Produce` | Quelques ms | Disques ou réseau saturés. |
| **Consumer lag** | Stable, proche de 0 | Les consumers ne suivent plus le rythme. |

**L'architecture de l'atelier** :

```
 ┌──────────── machine Ubuntu ─────────────────────────────────────────────────────────┐
 │  nœud 1 ── exporteur JMX :7071 ─┐                                                    │
 │  nœud 2 ── exporteur JMX :7072 ─┼──◄── scrape toutes les 10 s ──┐                    │
 │  nœud 3 ── exporteur JMX :7073 ─┘                               │                    │
 │                                                       ┌─────────┴──────┐  requêtes  ┌─────────┐
 │  exporteur de lag (partie B) :9308 ◄──── scrape ──────│ Prometheus     │◄───────────│ Grafana │
 │    (Admin API : offsets validés et offsets de fin)    │ :9090 + alertes│   PromQL   │ :3000   │
 │                                                       └────────────────┘            └─────────┘
 └──────────────────────────────────────────────────────────────────────────────────────┘
```

---

## Partie A — Commandes natives et installation

### Étape 1 — Les premiers réflexes, avec les outils natifs

Avant tout outil de supervision, Kafka fournit de quoi vérifier sa santé en ligne de commande.

**Le quorum KRaft** :

```bash
kafka-metadata-quorum.sh --bootstrap-server $BS describe --status
kafka-metadata-quorum.sh --bootstrap-server $BS describe --replication
```

**Ce que vous devez voir** : un `LeaderId` (le contrôleur actif), 3 votants (`CurrentVoters`), puis pour chaque nœud un `Lag` de 0 ou presque : tous suivent le journal des métadonnées.

**Les partitions en mauvaise santé** :

```bash
kafka-topics.sh --bootstrap-server $BS --describe --under-replicated-partitions
kafka-topics.sh --bootstrap-server $BS --describe --under-min-isr-partitions
kafka-topics.sh --bootstrap-server $BS --describe --unavailable-partitions
```

| Option | Affiche |
| --- | --- |
| `--under-replicated-partitions` | Les partitions dont l'ISR est plus petit que la liste des réplicas. |
| `--under-min-isr-partitions` | Les partitions dont l'ISR est plus petit que `min.insync.replicas`. |
| `--unavailable-partitions` | Les partitions sans leader. |

**Ce que vous devez voir** : rien. Une liste vide est une bonne nouvelle.

**Provoquez un problème** : arrêtez le nœud 3, puis relancez la première commande.

```bash
~/kafka-ateliers/KAFKA_JAVA/atelier-01-installation/scripts/07_arreter_noeud.sh 3
kafka-topics.sh --bootstrap-server $BS --describe --under-replicated-partitions | head -5
```

**Ce que vous devez voir** : de nombreuses partitions, avec `Isr` sans le nœud 3. Laissez-le arrêté : l'étape 3 le redémarre.

**La place occupée sur disque**, par partition et par nœud :

```bash
kafka-log-dirs.sh --bootstrap-server $BS --describe --topic-list __consumer_offsets | grep -o '"size":[0-9]*' | head -5
```

**Le retard de tous les groupes** :

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --describe --all-groups 2>/dev/null | head -20
```

Ces commandes donnent une photo **à un instant**. Pour suivre l'évolution dans le temps, être alerté la nuit et voir l'historique d'un incident, il faut un outil de supervision.

### Étape 2 — Installer l'exporteur JMX

```bash
./scripts/01_installer_jmx_exporter.sh
cat config/kafka-jmx-exporter.yml
```

L'exporteur est un **agent Java** : un fichier `.jar` que la JVM charge au démarrage, avec l'option `-javaagent:<jar>=<port>:<règles>`. Il ne modifie pas Kafka.

**Les règles** transforment le nom d'un MBean en nom de métrique Prometheus. Par exemple :

```yaml
- pattern: 'kafka.server<type=ReplicaManager, name=(UnderReplicatedPartitions|...)><>Value'
  name: kafka_server_replicamanager_$1
  type: GAUGE
```

| Élément | Rôle |
| --- | --- |
| `pattern` | Une expression régulière sur le nom du MBean, au format `domaine<clé=valeur, ...><>attribut`. |
| `(...)` et `$1` | Le texte capturé entre parenthèses est réutilisé dans le nom ou les étiquettes. |
| `name` | Le nom de la métrique. Avec `lowercaseOutputName`, il est mis en minuscules : `kafka_server_replicamanager_underreplicatedpartitions`. |
| `type` | `GAUGE` (jauge) ou `COUNTER` (compteur). |
| `labels` | Les étiquettes : par exemple `topic`, pour avoir une série par topic. |

Un MBean qui ne correspond à aucune règle n'est pas publié : on ne garde que l'essentiel. Les métriques de la JVM (mémoire, ramasse-miettes, threads) sont publiées en plus, automatiquement.

### Étape 3 — Le redémarrage roulant

Pour charger l'agent, chaque nœud doit redémarrer. Pour ne pas interrompre le service, on les redémarre **un par un**, en attendant chaque fois que toutes les partitions soient de nouveau répliquées.

```bash
cat scripts/03_redemarrer_cluster_avec_exporter.sh
./scripts/03_redemarrer_cluster_avec_exporter.sh
```

Pour chaque nœud, le script :

1. arrête proprement le nœud (`kill` = signal `SIGTERM`) : il transfère d'abord ses partitions leader aux autres nœuds ;
2. le redémarre avec `KAFKA_OPTS="-javaagent:..."` (voir `scripts/02_demarrer_noeud_avec_exporter.sh`) ;
3. attend que `kafka-topics.sh --describe --under-replicated-partitions` ne renvoie plus rien.

**Ce que vous devez voir** : pour chaque nœud, quelques partitions sous-répliquées pendant la resynchronisation, puis `Toutes les partitions sont répliquées`. Le nœud 3, arrêté à l'étape 1, est simplement démarré.

> **Pendant le redémarrage**, lancez dans un autre terminal un producer console avec `--command-property acks=all` : les messages continuent d'être acceptés. C'est l'intérêt du redémarrage roulant, et de RF = 3 avec `min.insync.replicas=2`.

**Regardez les métriques d'un nœud** :

```bash
curl -s localhost:7071/metrics | grep '^kafka_' | head -20
curl -s localhost:7071/metrics | grep -E '^kafka_server_replicamanager_(underreplicatedpartitions|partitioncount|leadercount)'
curl -s localhost:7071/metrics | grep -c '^jvm_'
```

**Ce que vous devez voir** : des lignes `nom{étiquettes} valeur`, par exemple `kafka_server_replicamanager_underreplicatedpartitions 0.0`, et plusieurs dizaines de métriques `jvm_`. C'est le **format texte de Prometheus**.

### Étape 4 — Compteurs et jauges

Lancez une charge régulière, dans un terminal dédié :

```bash
./scripts/07_generer_charge.sh
```

Le script envoie 200 messages par seconde dans le topic `monitoring-demo`, avec `kafka-producer-perf-test.sh`, pendant 10 minutes. Lisez deux fois le même compteur, à 10 secondes d'intervalle :

```bash
curl -s localhost:7071/metrics | grep 'messagesinpersec_total{topic="monitoring-demo"'
sleep 10
curl -s localhost:7071/metrics | grep 'messagesinpersec_total{topic="monitoring-demo"'
```

**Ce que vous devez voir** : une valeur qui a augmenté d'environ 650. Le nœud ne compte que les messages des partitions dont il est leader : 2 000 messages en 10 s, répartis sur 3 partitions, soit environ un tiers pour lui s'il est leader d'une partition. Un compteur ne dit rien seul ; c'est sa **vitesse** qui compte : Prometheus la calcule avec `rate()`.

### Étape 5 — Prometheus

```bash
./scripts/04_installer_prometheus.sh
cat config/prometheus.yml
./scripts/05_demarrer_prometheus.sh
```

| Élément de `prometheus.yml` | Rôle |
| --- | --- |
| `scrape_interval: 10s` | Interroger chaque cible toutes les 10 secondes. |
| `job_name: kafka` | Un groupe de cibles : les 3 exporteurs JMX. L'étiquette `noeud` identifie chaque nœud. |
| `job_name: lag` | L'exporteur de lag de la partie B, sur le port 9308. |
| `rule_files` | Les règles d'alerte (étape 6). |

Le script vérifie d'abord la configuration avec `promtool check config`, l'outil fourni avec Prometheus.

**Ouvrez** http://localhost:9090/targets (menu *Status > Target health*).

**Ce que vous devez voir** : les 3 cibles du job `kafka` et celle de `prometheus` à l'état **UP** ; la cible `lag` à l'état **DOWN** : c'est normal, son programme sera écrit en partie B.

**Interrogez Prometheus** dans l'onglet *Query* (bouton *Execute*, onglets *Table* et *Graph*) :

| Requête PromQL | Résultat |
| --- | --- |
| `up` | 1 pour chaque cible joignable, 0 sinon. |
| `kafka_server_replicamanager_partitioncount` | Le nombre de partitions hébergées par chaque nœud. |
| `sum(kafka_controller_kafkacontroller_activecontrollercount)` | Le nombre de contrôleurs actifs : 1. |
| `rate(kafka_server_brokertopicmetrics_messagesinpersec_total{topic="monitoring-demo"}[1m])` | Messages reçus par seconde, par nœud, en moyenne sur la dernière minute. |
| `sum(rate(kafka_server_brokertopicmetrics_messagesinpersec_total{topic="monitoring-demo"}[1m]))` | Le total pour le topic : environ 200. |
| `sum by (topic) (rate(kafka_server_brokertopicmetrics_messagesinpersec_total{topic!=""}[1m]))` | Le débit de chaque topic. |

La même requête est possible avec l'API HTTP de Prometheus :

```bash
curl -s 'localhost:9090/api/v1/query' --data-urlencode 'query=sum(kafka_controller_kafkacontroller_activecontrollercount)' | jq '.data.result[0].value'
```

### Étape 6 — Les alertes

```bash
cat config/alertes.yml
```

| Alerte | Condition | Délai |
| --- | --- | --- |
| `NoeudKafkaInjoignable` | `up{job="kafka"} == 0` | 30 s |
| `PartitionsSousRepliquees` | somme des partitions sous-répliquées > 0 | 1 min |
| `PartitionsHorsLigne` | partitions sans leader > 0 | 30 s |
| `PasUnSeulControleurActif` | somme des contrôleurs actifs ≠ 1 | 1 min |
| `RetardConsumerEleve` | lag d'un groupe sur un topic > 1 000 | 1 min |

Le délai (`for`) évite de déclencher une alerte pour un problème de quelques secondes. Une alerte passe de *inactive* à *pending* (condition vraie, depuis moins longtemps que le délai), puis à *firing*.

**Provoquez une panne** : arrêtez le nœud 3, et suivez la page http://localhost:9090/alerts.

```bash
~/kafka-ateliers/KAFKA_JAVA/atelier-01-installation/scripts/07_arreter_noeud.sh 3
```

**Ce que vous devez voir** : `NoeudKafkaInjoignable` puis `PartitionsSousRepliquees` passent en *pending*, puis en *firing* après leur délai. Redémarrez le nœud **avec son exporteur** :

```bash
./scripts/02_demarrer_noeud_avec_exporter.sh 3
```

Les alertes repassent à *inactive* une fois les réplicas resynchronisés.

> En production, Prometheus envoie les alertes à **Alertmanager**, qui les regroupe et prévient l'équipe (courriel, messagerie, astreinte). Grafana sait aussi gérer des alertes.

### Étape 7 — Grafana

```bash
./scripts/06_installer_grafana.sh
```

Le script installe Grafana depuis son dépôt APT officiel, puis le configure **automatiquement** (*provisioning*) :

| Fichier | Rôle |
| --- | --- |
| `grafana/provisioning/datasources/prometheus.yml` | Déclare Prometheus comme source de données. |
| `grafana/provisioning/dashboards/kafka.yml` | Indique le dossier où charger des tableaux de bord. |
| `grafana/dashboards/kafka-formation.json` | Le tableau de bord de l'atelier. |

**Ouvrez** http://localhost:3000, connectez-vous avec `admin` / `admin` (Grafana demande de changer le mot de passe), puis *Dashboards > Kafka - Formation > Kafka - Vue d'ensemble (atelier 9)*.

**Ce que vous devez voir** :

- en haut, 4 indicateurs : 3 nœuds en ligne, 1 contrôleur actif, 0 partition sous-répliquée, 0 hors ligne ;
- le débit du topic `monitoring-demo`, autour de 200 messages/s ;
- les partitions leader par nœud, le temps de traitement des écritures et la mémoire des JVM ;
- un panneau de lag vide : il sera rempli en partie B.

**À vous** :

1. Ouvrez le menu d'un panneau, puis *Edit* : la requête PromQL est celle de l'étape 5.
2. Arrêtez le nœud 2 pendant une minute, puis redémarrez-le avec `./scripts/02_demarrer_noeud_avec_exporter.sh 2`. Observez les indicateurs et la répartition des leaders. Après le redémarrage, les leaders reviennent-ils sur le nœud 2 ? (Indice : `auto.leader.rebalance.enable`, actif par défaut, agit au bout de quelques minutes.)
3. Ajoutez un panneau *Taille des topics sur disque* avec la requête `sum by (topic) (kafka_log_log_size{topic!~"__.*"})` et l'unité *bytes*.

### Étape 8 — Le consumer lag, en natif

Le lag n'est **pas** publié par les brokers : chaque nœud connaît les offsets de fin de ses partitions, mais le calcul du lag demande aussi les offsets validés des groupes. Observons-le d'abord avec les outils natifs.

1. Lisez `monitoring-demo` avec un groupe, quelques secondes, puis arrêtez (`Ctrl+C`) :

   ```bash
   kafka-console-consumer.sh --bootstrap-server $BS --topic monitoring-demo --group groupe-console > /dev/null
   ```

2. Regardez le lag augmenter, pendant que la charge continue :

   ```bash
   kafka-consumer-groups.sh --bootstrap-server $BS --describe --group groupe-console
   sleep 10
   kafka-consumer-groups.sh --bootstrap-server $BS --describe --group groupe-console
   ```

**Ce que vous devez voir** : la colonne `LAG` augmente d'environ 2 000 en 10 secondes, au total sur les 3 partitions : personne ne consomme. Relancez le consumer : le lag retombe à 0 en quelques secondes.

Pour suivre le lag dans Prometheus et Grafana, il faut un programme qui le calcule et le publie : c'est la partie B.

### Récapitulatif des commandes natives

| Besoin | Commande |
| --- | --- |
| État du quorum | `kafka-metadata-quorum.sh --bootstrap-server $BS describe --status` (ou `--replication`) |
| Partitions sous-répliquées / sous min ISR / sans leader | `kafka-topics.sh --describe --under-replicated-partitions` / `--under-min-isr-partitions` / `--unavailable-partitions` |
| Taille sur disque | `kafka-log-dirs.sh --describe --topic-list <topics>` |
| Lag de tous les groupes | `kafka-consumer-groups.sh --describe --all-groups` |
| Démarrer un nœud avec l'exporteur | `KAFKA_OPTS="-javaagent:<jar>=<port>:<règles.yml>" kafka-server-start.sh -daemon ...` |
| Lire les métriques d'un nœud | `curl -s localhost:7071/metrics` |
| Vérifier la configuration de Prometheus | `promtool check config config/prometheus.yml` |
| Recharger la configuration de Prometheus | `curl -X POST localhost:9090/-/reload` |
| Requête PromQL en ligne de commande | `curl -s localhost:9090/api/v1/query --data-urlencode 'query=...'` |

---

## Partie B — Code Java

### B.1 Le module de l'atelier

| Fichier | Rôle |
| --- | --- |
| `ExporteurLag.java` | Calcule le lag de tous les groupes avec l'API d'administration, et le publie pour Prometheus sur http://localhost:9308/metrics. |
| `ConsumerLent.java` | Un consumer volontairement lent, qui affiche ses propres métriques. |

```bash
cd ~/kafka-ateliers/KAFKA_JAVA
mvn -q -pl atelier-09-monitoring compile
```

Le module n'utilise **aucune bibliothèque Prometheus** : le format texte des métriques est simple, et Java fournit un petit serveur HTTP (`com.sun.net.httpserver.HttpServer`).

### B.2 L'exporteur de lag : `ExporteurLag.java`

À chaque requête de Prometheus sur `/metrics`, le programme refait le calcul de l'atelier 4 (`InspecterGroupe`), pour tous les groupes :

```java
for (GroupListing groupe : admin.listGroups().all().get(10, TimeUnit.SECONDS)) {          // 1. les groupes
    Map<TopicPartition, OffsetAndMetadata> valides =
            admin.listConsumerGroupOffsets(id).partitionsToOffsetAndMetadata().get(...); // 2. offsets validés
    Map<TopicPartition, ListOffsetsResultInfo> fins =
            admin.listOffsets(demande).all().get(...);                                    // 3. offsets de fin
    // 4. lag = fin - validé, écrit au format Prometheus :
    //    kafka_consumergroup_lag{consumergroup="groupe-lent",topic="monitoring-demo",partition="0"} 1520
}
```

| Élément | Rôle |
| --- | --- |
| `admin.listGroups()` | Liste tous les groupes (protocole classique, protocole `consumer`, groupes Streams, groupes de partage). Les groupes de partage (*share groups*) sont écartés : ils n'ont pas d'offsets validés. |
| `HttpServer.create(...)` et `createContext("/metrics", ...)` | Un serveur web minimal, avec une seule adresse. |
| `# HELP` et `# TYPE` | Les lignes de description du format Prometheus : le texte d'aide et le type (`gauge`). |
| `kafka_lag_exporter_succes` | Vaut 0 si le calcul a échoué (cluster injoignable) : on peut aussi surveiller l'exporteur lui-même. |

Les noms des métriques sont ceux de **kafka_exporter**, l'exporteur de lag le plus répandu : le tableau de bord fonctionne avec l'un ou l'autre.

**Lancez-le** :

```bash
mvn -q -pl atelier-09-monitoring exec:java
```

Dans un autre terminal :

```bash
curl -s localhost:9308/metrics | grep -E 'groupe-console|succes'
```

**Ce que vous devez voir** : une ligne `kafka_consumergroup_lag` par partition du groupe `groupe-console` de l'étape 8, et `kafka_lag_exporter_succes 1`. Sur http://localhost:9090/targets, la cible `lag` passe à **UP**.

### B.3 Un consumer trop lent : `ConsumerLent.java`

```java
for (ConsumerRecord<String, String> ignore : consumer.poll(Duration.ofSeconds(1))) {
    Thread.sleep(pause);   // le "traitement" : 20 ms par message, soit au plus 50 messages/s
}
afficherMetriques(consumer.metrics());   // toutes les 5 secondes
```

| Métrique du client | Signification |
| --- | --- |
| `records-lag-max` | Le plus grand retard, en messages, parmi les partitions de **ce** consumer. Le client connaît son propre lag : c'est le point de vue de l'application. |
| `records-consumed-rate` | Messages consommés par seconde. |
| `fetch-rate` | Requêtes de lecture envoyées aux brokers par seconde. |
| `commit-rate` | Validations d'offsets par seconde (validation automatique toutes les 5 s par défaut). |

Le client Java calcule des centaines de métriques, accessibles par `consumer.metrics()` et publiées en JMX, comme celles des brokers.

**Le scénario** (la charge de 200 messages/s tourne toujours ; sinon relancez `./scripts/07_generer_charge.sh`) :

1. Lancez un consumer lent :
   ```bash
   mvn -q -pl atelier-09-monitoring exec:java -Dexec.mainClass=fr.formation.kafka.atelier09.ConsumerLent
   ```
   **Ce que vous devez voir** : `records-consumed-rate` autour de 50 et `records-lag-max` qui augmente. Dans Grafana, la courbe `groupe-lent / monitoring-demo` monte d'environ 150 messages par seconde. Au bout d'une minute environ au-dessus de 1 000, l'alerte `RetardConsumerEleve` passe à *firing* (http://localhost:9090/alerts).

2. Ajoutez un deuxième, puis un troisième consumer lent, dans d'autres terminaux (même commande).
   **Ce que vous devez voir** : le groupe se rééquilibre ; avec 3 consumers à 50 messages/s, la capacité est de 150 messages/s : le lag augmente encore, mais moins vite.

3. Accélérez les consumers : arrêtez-les et relancez-les avec 5 ms par message (`-Dexec.args="5"`).
   **Ce que vous devez voir** : le lag diminue, jusqu'à 0, et l'alerte s'éteint.

4. Lancez un quatrième consumer : il ne reçoit aucune partition (`records-consumed-rate` à 0). Le nombre de partitions limite le nombre de consumers utiles d'un groupe (atelier 4).

**À vous** : quelle est la capacité minimale d'un groupe pour que le lag reste stable ? Que faire si un seul consumer ne suffit plus et que le topic n'a qu'une partition ?

> Le lag mesuré par l'exporteur dépend des offsets **validés**. `ConsumerLent` valide automatiquement toutes les 5 secondes (`enable.auto.commit`, par défaut) : le lag publié peut donc avoir jusqu'à 5 secondes de retard sur `records-lag-max`.

### B.4 Exercices

1. Ajoutez à `ExporteurLag` une métrique `kafka_consumergroup_members` : le nombre de membres de chaque groupe, obtenu avec `admin.describeConsumerGroups(...)` (méthode `members()`). Ajoutez le panneau correspondant dans Grafana.
2. Le calcul a lieu à chaque requête sur `/metrics`. Si deux serveurs Prometheus interrogeaient l'exporteur, le cluster recevrait deux fois plus de requêtes. Modifiez le programme pour calculer les lags toutes les 10 secondes dans un thread séparé, et ne servir sur `/metrics` que le dernier résultat.
3. Lancez `ConsumerLent` avec l'exporteur JMX, pour publier toutes ses métriques à Prometheus :
   ```bash
   MAVEN_OPTS="-javaagent:$HOME/monitoring/jmx_prometheus_javaagent-1.7.0.jar=7080:$PWD/atelier-09-monitoring/config/client-jmx-exporter.yml" \
     mvn -q -pl atelier-09-monitoring exec:java -Dexec.mainClass=fr.formation.kafka.atelier09.ConsumerLent
   ```
   Écrivez le fichier `client-jmx-exporter.yml`, avec une règle pour les MBeans `kafka.consumer<type=consumer-fetch-manager-metrics, client-id=(.+)><>records-lag-max`. Ajoutez la cible `localhost:7080` à Prometheus.

---

## Option Docker

Prometheus et Grafana peuvent tourner en conteneurs, à la place des étapes 5 et 7 (l'exporteur JMX reste chargé dans les nœuds Kafka, étapes 2 et 3) :

```bash
cd docker
docker compose up -d
docker compose ps
```

Le fichier [`docker/docker-compose.yml`](docker/docker-compose.yml) réutilise les mêmes fichiers de configuration (`config/`, `grafana/`). Les conteneurs partagent le réseau de la machine (`network_mode: host`, Linux uniquement) : ils joignent les exporteurs sur `localhost`, comme l'installation native.

**Avec le cluster Docker de l'atelier 1**, chargez l'exporteur dans chaque conteneur Kafka : montez le `.jar` et le fichier de règles dans le conteneur, ajoutez la variable `KAFKA_OPTS: "-javaagent:/opt/jmx/jmx_prometheus_javaagent-1.7.0.jar=7071:/opt/jmx/kafka-jmx-exporter.yml"` et publiez le port (7071, 7072 et 7073 côté machine).

---

## Erreurs fréquentes

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| Cible `kafka` à l'état DOWN dans Prometheus | Le nœud a été démarré sans l'exporteur (par exemple avec les scripts de l'atelier 1). | Arrêtez-le, puis `./scripts/02_demarrer_noeud_avec_exporter.sh <N>`. |
| Le nœud ne démarre pas, erreur sur `-javaagent` | Chemin du `.jar` ou du fichier de règles incorrect, ou port déjà utilisé. | Vérifiez les chemins et `ss -ltnp \| grep 707` ; lisez `~/kafka-logs/node-N/kafkaServer.out`. |
| `curl localhost:7071/metrics` ne montre que des métriques `jvm_` | Les règles ne correspondent à aucun MBean (erreur dans un motif). | Testez avec la règle `- pattern: '.*'` pour voir tous les noms, puis corrigez le motif. |
| Une requête PromQL ne renvoie rien | Faute dans le nom ou les étiquettes, ou intervalle de `rate()` trop court. | Tapez le début du nom dans *Query* (autocomplétion) ; utilisez au moins `[1m]` avec une collecte toutes les 10 s. |
| `promtool check config` échoue | Erreur de syntaxe YAML (indentation, tabulations). | Le message indique la ligne ; YAML n'accepte que des espaces. |
| Grafana : « No data » dans tous les panneaux | Source de données absente ou Prometheus arrêté. | *Connections > Data sources > Prometheus > Test* ; vérifiez http://localhost:9090. |
| Le tableau de bord n'apparaît pas dans Grafana | Fichier JSON absent du dossier configuré, ou droits insuffisants. | `ls /var/lib/grafana/dashboards/kafka` ; `sudo journalctl -u grafana-server`. |
| Panneau de lag vide | L'exporteur de lag ne tourne pas, ou aucun groupe n'a d'offsets validés. | Lancez l'exporteur de la partie B ; vérifiez `curl localhost:9308/metrics`. |
| Le lag publié ne revient pas à 0 alors que le consumer a tout lu | Les offsets ne sont validés que périodiquement, ou le consumer est arrêté. | Attendez la prochaine validation (5 s par défaut) ; un groupe arrêté garde son dernier lag. |
| `Address already in use` au démarrage de l'exporteur de lag | Le port 9308 est déjà utilisé (une autre instance, ou kafka_exporter). | Arrêtez l'autre programme, ou changez de port : `PORT=9309`. |

---

## Résumé

- Les outils natifs (`kafka-metadata-quorum.sh`, `kafka-topics.sh --under-replicated-partitions`, `kafka-consumer-groups.sh`) donnent une **photo** de la santé du cluster.
- Kafka publie des centaines de **métriques JMX**. L'**exporteur JMX**, chargé comme agent Java, les publie au format **Prometheus**.
- Charger l'agent demande un **redémarrage roulant** : un nœud à la fois, en attendant la resynchronisation des réplicas. Le service n'est jamais interrompu.
- **Prometheus** collecte les métriques, les stocke et évalue les **alertes** ; **PromQL** calcule des vitesses (`rate`) et des regroupements (`sum by`).
- **Grafana** affiche des tableaux de bord, configurés automatiquement (*provisioning*).
- À surveiller en priorité : nœuds joignables, **1** contrôleur actif, **0** partition sous-répliquée ou hors ligne, débits, et **consumer lag**.
- Le lag n'est pas publié par les brokers : il se **calcule** à partir des offsets validés et des offsets de fin. Quand il augmente, il faut des consumers plus rapides ou plus nombreux, dans la limite du nombre de partitions.

## Questions de vérification

1. Quelle est la différence entre un compteur et une jauge ? Donnez un exemple de chaque dans Kafka.
2. Pourquoi redémarre-t-on les nœuds un par un, et qu'attend-on entre deux nœuds ?
3. Que signifie `UnderReplicatedPartitions` > 0 sur un nœud ? Et `OfflinePartitionsCount` > 0 ?
4. Pourquoi le lag n'est-il pas une métrique publiée par les brokers ?
5. Le lag d'un groupe augmente régulièrement. Citez deux solutions, et leur limite.

<details>
<summary>Réponses</summary>

1. Un compteur ne fait qu'augmenter (nombre total de messages reçus : on regarde sa vitesse avec `rate`) ; une jauge monte et descend (partitions sous-répliquées, mémoire utilisée, lag).
2. Pour que le cluster reste disponible : avec RF = 3 et `min.insync.replicas=2`, un seul nœud arrêté ne bloque ni les lectures ni les écritures `acks=all`. On attend que toutes les partitions soient de nouveau complètement répliquées, sinon arrêter le nœud suivant pourrait faire tomber certaines partitions sous `min.insync.replicas`.
3. `UnderReplicatedPartitions` > 0 : un réplica n'est pas à jour, souvent parce qu'un nœud est arrêté, lent ou saturé. Les données sont moins protégées. `OfflinePartitionsCount` > 0 : des partitions n'ont plus de leader, elles sont inutilisables : c'est une panne.
4. Le lag combine deux informations : l'offset de fin de chaque partition (connu du leader de la partition) et l'offset validé par chaque groupe (connu du coordinateur du groupe, souvent un autre nœud). Il faut un client qui interroge les deux, comme `kafka-consumer-groups.sh` ou un exporteur.
5. Accélérer le traitement (code plus rapide, traitement par lots) ; ajouter des consumers dans le groupe, au plus un par partition ; au-delà, augmenter le nombre de partitions, en sachant que cela change la répartition des clés (atelier 2).

</details>

## Bonus

### Bonus 1 — kafka_exporter

**kafka_exporter** est l'exporteur de lag le plus utilisé. Téléchargez-le depuis sa page GitHub (`danielqsj/kafka_exporter`), arrêtez votre exporteur de la partie B, puis lancez-le sur le même port :

```bash
./kafka_exporter --kafka.server=localhost:9092 --kafka.server=localhost:9192 --kafka.server=localhost:9292
```

Le panneau de lag de Grafana fonctionne sans modification : les noms de métriques sont les mêmes. Comparez les métriques publiées. Les groupes qui utilisent le nouveau protocole `group.protocol=consumer` (atelier 4) apparaissent-ils ?

### Bonus 2 — Une alerte Grafana

Dans Grafana, créez une règle d'alerte (*Alerting > Alert rules*) sur la requête `sum(kafka_server_replicamanager_underreplicatedpartitions)`, avec un seuil de 0 et un délai d'une minute. Arrêtez un nœud pour la déclencher. Comparez avec l'alerte équivalente de Prometheus.

### Bonus 3 — Pour le projet Vélib

Le projet final interroge l'API JCDecaux toutes les 30 à 60 secondes et publie l'état des stations. Quels panneaux ajouteriez-vous au tableau de bord pour surveiller cette chaîne ? Pensez au débit du topic des stations, au lag des consumers qui calculent les indicateurs, et à une alerte si **aucun** message n'est arrivé depuis 5 minutes (indice : `rate(...[5m]) == 0`).

---

*Atelier suivant : **Atelier 10 — Sécurité SASL_SSL et ACL**.*

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur.*
