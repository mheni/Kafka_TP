# Atelier 8 — Traitement de flux

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](../LICENCE.md)).

| Durée | Niveau | Chapitre du cours | Version Java |
| --- | --- | --- | --- |
| 3 h (1 h de commandes + 2 h de code) | Intermédiaire à avancé (atelier complémentaire) | Chapitre 7 : traitement de flux, Kafka Streams | Java 17 · kafka-streams 4.4.0 · JUnit 5 |

## Objectifs

À la fin de cet atelier, vous saurez :

1. Expliquer ce qu'est le **traitement de flux** : lire un topic, transformer chaque message, écrire le résultat dans un autre topic, en continu.
2. Distinguer les traitements **sans état** (filtrer, enrichir) et **avec état** (compter, cumuler, fenêtres de temps).
3. Distinguer un **flux** (KStream : des événements) et une **table** (KTable : la dernière valeur de chaque clé).
4. Faire tourner une application **Kafka Streams** et observer ce qu'elle crée dans le cluster : groupe, topics internes, état local.
5. **Redémarrer** et **réinitialiser** une application de traitement de flux.
6. Écrire des applications **Kafka Streams** : filtrer, enrichir, compter, agréger, fenêtres de temps, et les tester sans cluster.
7. Choisir une **garantie de traitement** : au moins une fois, ou exactement une fois.

## Prérequis

- **Ateliers 1 à 4 terminés** : cluster démarré, notions de consumer group et d'offset.
- Atelier 3 : l'idempotence et les `acks`.
- Dans chaque terminal :

  ```bash
  export BS=localhost:9092,localhost:9192,localhost:9292
  cd ~/kafka-ateliers/KAFKA_JAVA/atelier-08-streams
  ```

**Contenu du dossier** :

| Dossier | Contenu |
| --- | --- |
| [`scripts/`](scripts/) | Création des topics, générateur de commandes, nettoyage. |

## Déroulé

| Partie | Contenu | Durée |
| --- | --- | --- |
| Notions | Flux, tables, état, topologie, garanties | 15 min |
| Partie A | Commandes natives, en 7 étapes, avec l'application de démonstration de Kafka | 45 min |
| Partie B | Code Java : trois applications Kafka Streams (sans état, avec état, fenêtres) et leurs tests | 2 h |
| Fin | Erreurs fréquentes, résumé, questions, bonus | — |

---

## Les notions à connaître

| Notion | Explication |
| --- | --- |
| **Traitement de flux** | Un programme qui tourne en continu : il lit des messages dès leur arrivée, les transforme, et écrit les résultats dans d'autres topics. Le contraire d'un traitement « par lots », qui traite toutes les données une fois par nuit. |
| **Consume-transform-produce** | Le schéma de base : un consumer lit, le code transforme, un producer écrit. Toute application de traitement de flux suit ce schéma. |
| **Kafka Streams** | Une **bibliothèque Java** (et non un serveur) qui fait ce travail pour vous : vous décrivez les traitements, elle gère consumers, producers, état, reprise après panne et répartition de la charge. On lance autant d'instances que l'on veut de la même application. |
| **Sans état** (*stateless*) | Chaque message est traité seul : filtrer, modifier une valeur, changer la clé. |
| **Avec état** (*stateful*) | Le résultat dépend des messages précédents : compter, cumuler, faire une moyenne, joindre deux topics. Il faut **mémoriser** quelque chose entre deux messages. |
| **KStream** (flux) | Une suite d'événements indépendants : « alice a commandé un casque », « alice a commandé une pompe ». Chaque message s'ajoute aux autres. |
| **KTable** (table) | La dernière valeur de chaque clé : « alice : 2 commandes ». Un nouveau message **remplace** l'ancienne valeur de sa clé. C'est ce que représente un topic **compacté** (atelier 2). |
| **Topologie** | Le graphe des traitements : une **source** (topic d'entrée), des **processeurs** (filtre, comptage…), un ou plusieurs **puits** (topics de sortie). |
| **State store** | La mémoire d'une application avec état : une petite base de données locale (RocksDB), dans le répertoire `/tmp/kafka-streams/` par défaut. |
| **Topic changelog** | Une copie de chaque state store, dans un topic compacté. Si l'état local est perdu, il est **reconstruit** en relisant ce topic. |
| **Topic de repartition** | Un topic intermédiaire, utilisé quand on regroupe les messages par une autre clé : il faut alors redistribuer les messages pour qu'une même clé arrive à la même instance. |
| **`application.id`** | L'identifiant de l'application. C'est aussi le nom de son groupe de consumers et le préfixe de ses topics internes. |
| **Fenêtre** (*window*) | Un intervalle de temps pour une agrégation : « nombre de commandes par minute ». |
| **Au moins une fois** | Après une panne, des messages peuvent être retraités : pas de perte, mais des doublons possibles en sortie. |
| **Exactement une fois** | Lecture, mise à jour de l'état et écriture des résultats forment une **transaction** : chaque message produit son effet une seule fois, même en cas de panne. |

**Le schéma d'une application de traitement de flux** :

```
                         ┌─────────────── application (1 ou plusieurs instances) ───────────────┐
 commandes-flux ──lit──► │ source ─► filtre ─► enrichit ─► compte par client ─► puits           │ ──écrit──► commandes-par-client
 (3 partitions)          │                                        │ state store (local)          │            (topic compacté)
                         └────────────────────────────────────────┼─────────────────────────────┘
                                                                  ▼ copie
                                                   <application.id>-...-changelog (topic compacté)
```

---

## Partie A — Commandes natives

La distribution de Kafka contient une application Kafka Streams de démonstration, **WordCount**, qui compte les mots des phrases envoyées dans un topic. Elle permet d'observer tout le fonctionnement de Kafka Streams sans écrire de code.

### Étape 1 — Créer les topics de WordCount

```bash
kafka-topics.sh --bootstrap-server $BS --create --topic streams-plaintext-input \
  --partitions 3 --replication-factor 3
kafka-topics.sh --bootstrap-server $BS --create --topic streams-wordcount-output \
  --partitions 3 --replication-factor 3 --config cleanup.policy=compact
```

- `streams-plaintext-input` reçoit des phrases : c'est un **flux**.
- `streams-wordcount-output` reçoit, pour chaque mot (la clé), son nombre d'apparitions (la valeur). Seule la dernière valeur de chaque mot compte : c'est une **table**, d'où la compaction.

### Étape 2 — Lancer WordCount et lui envoyer des phrases

Ouvrez **trois terminaux**.

**Terminal 1**, l'application :

```bash
kafka-run-class.sh org.apache.kafka.streams.examples.wordcount.WordCountDemo
```

- `kafka-run-class.sh` lance une classe Java avec toutes les bibliothèques de Kafka.
- L'application se connecte à `localhost:9092` et s'appelle `streams-wordcount` : c'est son `application.id`.
- Elle affiche des journaux, puis attend des messages. Laissez-la tourner.

Son traitement, en Kafka Streams :

```java
builder.<String, String>stream("streams-plaintext-input")
       .flatMapValues(phrase -> Arrays.asList(phrase.toLowerCase().split("\\W+")))  // une phrase -> des mots
       .groupBy((cle, mot) -> mot)                                                  // regrouper par mot
       .count()                                                                     // compter : une KTable
       .toStream()
       .to("streams-wordcount-output", Produced.with(Serdes.String(), Serdes.Long()));
```

**Terminal 2**, le résultat :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic streams-wordcount-output --from-beginning \
  --formatter-property print.key=true \
  --formatter-property key.deserializer=org.apache.kafka.common.serialization.StringDeserializer \
  --formatter-property value.deserializer=org.apache.kafka.common.serialization.LongDeserializer
```

Les valeurs sont des nombres binaires (type `Long`, sur 8 octets) : `LongDeserializer` les affiche en clair.

**Terminal 3**, les phrases :

```bash
kafka-console-producer.sh --bootstrap-server $BS --topic streams-plaintext-input
```

Tapez, une ligne à la fois :

```
kafka streams compte les mots
kafka est rapide
kafka kafka kafka
```

**Ce que vous devez voir** dans le terminal 2, après quelques secondes :

```
kafka	1
streams	1
compte	1
les	1
mots	1
kafka	2
est	1
rapide	1
kafka	5
```

Le mot `kafka` apparaît plusieurs fois, avec un nombre qui augmente : chaque ligne est une **mise à jour** de la table. Le topic de sortie est le journal des modifications de la table. Selon le moment où l'application valide son travail, vous pouvez voir `kafka 3`, `kafka 4` puis `kafka 5`, ou directement `kafka 5` : le cache de Kafka Streams regroupe les mises à jour d'une même clé.

### Étape 3 — Ce que l'application a créé dans le cluster

**Les topics internes** :

```bash
kafka-topics.sh --bootstrap-server $BS --list | grep streams-wordcount
```

**Ce que vous devez voir** : en plus du topic de sortie, deux topics créés par l'application, dont le nom commence par `streams-wordcount-` :

| Topic | Rôle |
| --- | --- |
| `...-repartition` | `groupBy` change la clé (la phrase devient un mot) : les messages sont redistribués par mot, pour qu'un même mot soit toujours compté par la même instance. |
| `...-changelog` | La copie du state store qui contient les compteurs. |

Décrivez le topic changelog :

```bash
kafka-topics.sh --bootstrap-server $BS --describe --topic $(kafka-topics.sh --bootstrap-server $BS --list | grep 'streams-wordcount.*changelog')
```

**Ce que vous devez voir** : `cleanup.policy=compact`. Seul le dernier compteur de chaque mot est utile.

**Le groupe de consumers** porte le nom de l'application :

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group streams-wordcount
```

**Ce que vous devez voir** : le groupe lit le topic d'entrée **et** le topic de repartition : l'application est en fait formée de deux sous-topologies reliées par ce topic. Le lag est de 0.

**L'état local** :

```bash
ls -R /tmp/kafka-streams/streams-wordcount | head -20
```

**Ce que vous devez voir** : un répertoire par **tâche** avec état (`1_0`, `1_1`, `1_2` : sous-topologie 1, partitions 0 à 2), contenant les fichiers RocksDB des compteurs. Une tâche traite une partition ; c'est l'unité de travail que Kafka Streams répartit entre les instances.

### Étape 4 — Redémarrer : l'état est conservé

1. Dans le terminal 1, arrêtez WordCount avec `Ctrl+C`.
2. Dans le terminal 3, tapez `kafka encore`. Rien n'apparaît dans le terminal 2 : personne ne traite le message.
3. Relancez WordCount dans le terminal 1.

**Ce que vous devez voir** : `kafka 6` et `encore 1`. L'application a repris à l'offset validé, avec ses compteurs : l'état local était intact.

**Et si l'état local est perdu ?** Arrêtez WordCount, supprimez son état local, puis relancez-le :

```bash
rm -rf /tmp/kafka-streams/streams-wordcount
kafka-run-class.sh org.apache.kafka.streams.examples.wordcount.WordCountDemo
```

Tapez encore `kafka` dans le terminal 3.

**Ce que vous devez voir** : `kafka 7`, et non `kafka 1`. Au démarrage, Kafka Streams a reconstruit le state store en relisant le **topic changelog**. C'est ce qui permet de déplacer une application d'une machine à une autre, ou de remplacer une instance en panne.

### Étape 5 — Réinitialiser une application

Pour retraiter tout le topic d'entrée depuis le début (après avoir corrigé un bogue, par exemple), on **réinitialise** l'application.

1. Arrêtez WordCount (`Ctrl+C`) : la réinitialisation exige que l'application soit arrêtée.
2. Simulez d'abord la réinitialisation :

   ```bash
   kafka-streams-application-reset.sh --bootstrap-server $BS --application-id streams-wordcount \
     --input-topics streams-plaintext-input --dry-run
   ```

   **Ce que vous devez voir** : les offsets qui seraient replacés au début du topic d'entrée, et les topics internes qui seraient supprimés.

3. Réinitialisez pour de bon, puis supprimez l'état local :

   ```bash
   kafka-streams-application-reset.sh --bootstrap-server $BS --application-id streams-wordcount \
     --input-topics streams-plaintext-input
   rm -rf /tmp/kafka-streams/streams-wordcount
   ```

| Ce que fait l'outil | Ce qu'il ne fait pas |
| --- | --- |
| Replace les offsets du groupe au début des topics d'entrée. | Il ne supprime **pas** l'état local : c'est à vous de le faire (ou à l'application, avec `KafkaStreams.cleanUp()`). |
| Supprime les topics internes (repartition, changelog). | Il ne vide **pas** les topics de sortie. |

4. Relancez WordCount.

**Ce que vous devez voir** : dans le terminal 2, de nouveaux résultats qui repartent de 1 (`kafka 1`, `kafka 2`…) jusqu'à `kafka 7` : toutes les phrases ont été retraitées. Comme le topic de sortie n'a pas été vidé, les anciens résultats y sont toujours.

### Étape 6 — Le nouveau protocole des applications Kafka Streams

Depuis Kafka 4.2, les applications Kafka Streams peuvent utiliser un protocole de groupe qui leur est propre (KIP-1071), sur le modèle du nouveau protocole des consumers vu à l'atelier 4 : c'est le **broker** qui répartit les tâches entre les instances. Les brokers l'acceptent par défaut ; l'application doit le demander avec `group.protocol=streams`.

Arrêtez WordCount, supprimez son ancien groupe (protocole classique), puis relancez-la avec le nouveau protocole :

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --delete --group streams-wordcount
rm -rf /tmp/kafka-streams/streams-wordcount
echo "group.protocol=streams" > /tmp/streams.properties
kafka-run-class.sh org.apache.kafka.streams.examples.wordcount.WordCountDemo /tmp/streams.properties
```

Dans un autre terminal :

```bash
kafka-streams-groups.sh --bootstrap-server $BS --list
kafka-streams-groups.sh --bootstrap-server $BS --describe --group streams-wordcount
kafka-consumer-groups.sh --bootstrap-server $BS --list | grep streams-wordcount
```

**Ce que vous devez voir** : le groupe `streams-wordcount` est maintenant un **groupe Streams**, visible avec `kafka-streams-groups.sh` (état, membres, tâches), et non plus parmi les groupes de consumers. Pour réinitialiser une application qui utilise ce protocole, on utilise aussi `kafka-streams-groups.sh` (option `--reset-offsets`).

Arrêtez WordCount. Dans la suite de l'atelier, les applications utilisent le protocole classique, le défaut.

### Étape 7 — Le flux de commandes de la partie B

La partie B traite un flux de commandes. Créez les topics, puis lancez le générateur :

```bash
./scripts/01_creer_topics.sh
./scripts/02_generer_commandes.sh 10
```

Le générateur envoie des messages de la forme `alice|{"id":1001,"client":"alice","produit":"Casque","montant":59.00}` : la clé est le client, la valeur est une commande en JSON. Il lit ses arguments ainsi : `./scripts/02_generer_commandes.sh [nombre, 0 = sans fin] [pause en secondes]`.

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-flux --from-beginning \
  --formatter-property print.key=true --formatter-property print.partition=true --timeout-ms 5000
```

**Ce que vous devez voir** : les 10 commandes, et les commandes d'un même client toujours dans la même partition.

Pendant la partie B, laissez le générateur tourner **sans fin** dans un terminal dédié :

```bash
./scripts/02_generer_commandes.sh
```

### Récapitulatif des commandes natives

| Besoin | Commande |
| --- | --- |
| Lancer la démonstration WordCount | `kafka-run-class.sh org.apache.kafka.streams.examples.wordcount.WordCountDemo [fichier.properties]` |
| Lire des valeurs numériques | `kafka-console-consumer.sh ... --formatter-property value.deserializer=org.apache.kafka.common.serialization.LongDeserializer` |
| Topics internes d'une application | `kafka-topics.sh --list \| grep <application.id>` |
| Groupe d'une application (protocole classique) | `kafka-consumer-groups.sh --describe --group <application.id>` |
| Groupe d'une application (protocole streams) | `kafka-streams-groups.sh --describe --group <application.id>` |
| État local | `ls /tmp/kafka-streams/<application.id>` |
| Réinitialiser (application arrêtée) | `kafka-streams-application-reset.sh --application-id <id> --input-topics <topics> [--dry-run]`, puis supprimer l'état local |
| Générer des commandes | `./scripts/02_generer_commandes.sh [nombre] [pause]` |

---

## Partie B — Code Java avec Kafka Streams

### B.1 Le module de l'atelier

| Fichier | Rôle |
| --- | --- |
| `Parametres.java` | Les noms des topics, la configuration commune (`application.id`, `state.dir`…) et le démarrage d'une application (`executer`). |
| `Json.java` | Lecture et écriture des commandes JSON avec Jackson. |
| `FiltreCommandes.java` | Traitement **sans état** : filtrer et enrichir. |
| `StatistiquesClients.java` | Traitement **avec état** : compter et cumuler par client, exactement une fois. |
| `CommandesParMinute.java` | Agrégation par **fenêtre** d'une minute. |
| `src/test/.../*Test.java` | Tests des topologies **sans cluster**, avec `TopologyTestDriver`. |

Le module dépend de `kafka-streams`, qui apporte aussi `kafka-clients`. **Commencez par les tests** : ils tournent sans cluster, en quelques secondes.

```bash
cd ~/kafka-ateliers/KAFKA_JAVA
mvn -q -pl atelier-08-streams test
```

**Ce que vous devez voir** : `Tests run: 1, Failures: 0` pour chaque classe de test, et `BUILD SUCCESS` sans l'option `-q`.

### B.2 Un traitement sans état : `FiltreCommandes.java`

```java
StreamsBuilder builder = new StreamsBuilder();
builder.stream("commandes-flux", Consumed.with(Serdes.String(), Serdes.String()))
       .mapValues(Json::lire)                                    // texte -> objet JSON (ou null)
       .filter((client, commande) -> commande != null && commande.path("montant").asDouble() >= 100)
       .mapValues(FiltreCommandes::ajouterTtc)                   // ajoute "montant_ttc"
       .peek((client, valeur) -> System.out.println(...))        // observe, sans modifier
       .to("commandes-importantes", Produced.with(Serdes.String(), Serdes.String()));
Topology topologie = builder.build();
```

| Élément | Rôle |
| --- | --- |
| `StreamsBuilder` | L'objet qui sert à décrire la topologie. Rien ne s'exécute encore : `build()` renvoie la description. |
| `stream(topic, Consumed.with(...))` | La **source** : un `KStream`. `Consumed` indique comment décoder clé et valeur. |
| `Serdes.String()` | Un **Serde** (*serializer/deserializer*) : il sait écrire **et** lire un type. Il en existe pour `Long`, `Double`, `Integer`, des octets… |
| `mapValues` | Transforme la valeur, sans toucher à la clé. |
| `filter` | Garde les messages pour lesquels la condition est vraie. |
| `peek` | Exécute une action sur chaque message (afficher), sans le modifier. |
| `to(topic, Produced.with(...))` | Le **puits** : écrit dans un topic. |
| `KafkaStreams` | L'objet qui **exécute** la topologie : voir `Parametres.executer`. `start()` démarre les threads, `close()` les arrête proprement. |

Les messages illisibles deviennent `null` dans `Json.lire`, puis sont écartés par `filter`. Sans cette précaution, une exception dans le traitement arrêterait l'application.

**Lancez-la** (le générateur tourne dans un autre terminal) :

```bash
mvn -q -pl atelier-08-streams exec:java
```

**Ce que vous devez voir** :

1. La description de la topologie, affichée au démarrage :
   ```
   Topologies:
      Sub-topology: 0
       Source: KSTREAM-SOURCE-0000000000 (topics: [commandes-flux])
         --> KSTREAM-MAPVALUES-0000000001
       Processor: KSTREAM-MAPVALUES-0000000001 (stores: [])
         --> KSTREAM-FILTER-0000000002
       ...
       Sink: KSTREAM-SINK-0000000005 (topic: commandes-importantes)
   ```
2. Les changements d'état : `CREATED -> REBALANCING`, puis `REBALANCING -> RUNNING`.
3. Les commandes de 100 € ou plus, avec leur montant TTC.

Dans un autre terminal, lisez le résultat :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-importantes \
  --formatter-property print.key=true
```

**À vous** : arrêtez l'application (`Ctrl+C`), attendez 30 secondes, relancez-la. Les commandes arrivées pendant l'arrêt sont-elles traitées ? Pourquoi ?

### B.3 Un traitement avec état : `StatistiquesClients.java`

```java
KGroupedStream<String, String> parClient = builder.stream(...)
        .filter(...)
        .groupByKey(Grouped.with(Serdes.String(), Serdes.String()));

KTable<String, Long> nombre = parClient.count(
        Materialized.<String, Long, KeyValueStore<Bytes, byte[]>>as("nb-par-client")
                .withValueSerde(Serdes.Long()));

KTable<String, Double> total = parClient.aggregate(
        () -> 0.0,                                             // valeur initiale
        (client, valeur, cumul) -> cumul + Json.montant(valeur),  // nouveau cumul
        Materialized.<String, Double, KeyValueStore<Bytes, byte[]>>as("cumul-par-client")
                .withValueSerde(Serdes.Double()));

nombre.toStream().to("commandes-par-client", Produced.with(Serdes.String(), Serdes.Long()));
```

| Élément | Rôle |
| --- | --- |
| `groupByKey` | Regroupe les messages par clé. La clé est déjà le client : pas besoin de topic de repartition. Avec `groupBy(...)`, qui change la clé, Kafka Streams en créerait un (comme WordCount). |
| `count` | Compte les messages de chaque clé. Le résultat est une **KTable**. |
| `aggregate` | Agrégation générale : une valeur initiale, et une fonction qui calcule la nouvelle valeur à partir de l'ancienne et du message. |
| `Materialized.as("nb-par-client")` | Nomme le **state store** : le topic changelog s'appellera `statistiques-clients-nb-par-client-changelog`. `withValueSerde` indique comment stocker les valeurs. |
| `toStream()` | Transforme la table en flux de ses **mises à jour**, pour les écrire dans un topic. |
| `processing.guarantee=exactly_once_v2` | Défini dans `main` : chaque commande est comptée **exactement une fois**, même en cas de panne. Kafka Streams utilise les transactions Kafka (voir la question 5). |

**Lancez-la** :

```bash
mvn -q -pl atelier-08-streams exec:java -Dexec.mainClass=fr.formation.kafka.atelier08.StatistiquesClients
```

**Ce que vous devez voir** : pour chaque commande, le nouveau total du client. Lisez les deux tables, avec les bons désérialiseurs :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-par-client --from-beginning \
  --formatter-property print.key=true \
  --formatter-property value.deserializer=org.apache.kafka.common.serialization.LongDeserializer
kafka-console-consumer.sh --bootstrap-server $BS --topic total-par-client --from-beginning \
  --formatter-property print.key=true \
  --formatter-property value.deserializer=org.apache.kafka.common.serialization.DoubleDeserializer
```

Regardez les topics internes et l'état local :

```bash
kafka-topics.sh --bootstrap-server $BS --list | grep statistiques-clients
ls /tmp/kafka-streams/statistiques-clients
```

**Ce que vous devez voir** : deux topics changelog, un par state store ; pas de topic de repartition. Trois répertoires de tâches (`0_0`, `0_1`, `0_2`) : une par partition de `commandes-flux`.

**Ajoutez une deuxième instance**, sur la même machine. Elle a besoin de son propre répertoire d'état :

```bash
STATE_DIR=/tmp/kafka-streams-2 mvn -q -pl atelier-08-streams exec:java \
    -Dexec.mainClass=fr.formation.kafka.atelier08.StatistiquesClients
```

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group statistiques-clients --members
```

**Ce que vous devez voir** : deux membres, qui se partagent les 3 partitions. Chaque instance n'affiche plus que les clients de ses partitions. Arrêtez la première instance : la seconde reprend ses partitions, restaure l'état correspondant depuis les topics changelog, et les totaux continuent sans repartir de zéro.

### B.4 Une agrégation par fenêtre : `CommandesParMinute.java`

```java
builder.stream("commandes-flux", ...)
       .groupByKey(...)
       .windowedBy(TimeWindows.ofSizeAndGrace(Duration.ofMinutes(1), Duration.ofSeconds(10)))
       .count()                                        // KTable<Windowed<String>, Long>
       .toStream()
       .map((fenetre, nombre) -> KeyValue.pair(
               fenetre.key() + "@" + HEURE.format(fenetre.window().startTime()), nombre))
       .to("commandes-par-minute", Produced.with(Serdes.String(), Serdes.Long()));
```

| Élément | Rôle |
| --- | --- |
| `TimeWindows.ofSizeAndGrace(1 min, 10 s)` | Fenêtres fixes d'une minute, qui se suivent sans se chevaucher (*tumbling*). Un message en retard de 10 secondes au plus est encore compté dans sa fenêtre. |
| Temps de l'événement | Kafka Streams utilise l'horodatage du message (*timestamp*), fixé par le producer, et non l'heure de traitement. Un message retraité plus tard tombe donc dans la bonne fenêtre. |
| `Windowed<String>` | La clé du résultat : le client **et** la fenêtre. `map` la transforme en texte lisible, `alice@14:05`. |

**Lancez-la**, puis lisez le résultat :

```bash
mvn -q -pl atelier-08-streams exec:java -Dexec.mainClass=fr.formation.kafka.atelier08.CommandesParMinute
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-par-minute \
  --formatter-property print.key=true \
  --formatter-property value.deserializer=org.apache.kafka.common.serialization.LongDeserializer
```

**Ce que vous devez voir** : des compteurs comme `alice@14:05 3`, qui augmentent pendant la minute, puis de nouvelles clés quand la minute change.

### B.5 Tester une topologie sans cluster

```java
TopologyTestDriver pilote = new TopologyTestDriver(FiltreCommandes.topologie(), props);
TestInputTopic<String, String> entree = pilote.createInputTopic("commandes-flux", new StringSerializer(), new StringSerializer());
TestOutputTopic<String, String> sortie = pilote.createOutputTopic("commandes-importantes", new StringDeserializer(), new StringDeserializer());

entree.pipeInput("bruno", "{\"id\":2,\"montant\":349.9}");
List<KeyValue<String, String>> resultats = sortie.readKeyValuesToList();
```

`TopologyTestDriver` exécute la topologie en mémoire, message par message, sans broker. C'est pour cette raison que chaque application expose sa topologie dans une méthode `topologie()`, séparée du démarrage. Pour une table, `readKeyValuesToMap()` garde la dernière valeur de chaque clé.

**À vous** : ajoutez un test qui vérifie qu'une commande d'exactement 100 € est gardée.

### B.6 Exercices

1. **Brancher** : dans `FiltreCommandes`, envoyez les commandes de vélos dans `commandes-velos` et les autres dans `commandes-accessoires`, avec `split()` et `branch(...)`. Créez d'abord les deux topics.
2. **Joindre** : créez un topic compacté `clients` (clé : client, valeur : ville), remplissez-le avec le producer console, puis lisez-le avec `builder.table("clients", ...)`. Ajoutez la ville à chaque commande avec `join` entre le KStream des commandes et cette KTable. Que se passe-t-il pour un client absent de la table ? Essayez `leftJoin`.
3. **Résultat final d'une fenêtre** : ajoutez `.suppress(Suppressed.untilWindowCloses(Suppressed.BufferConfig.unbounded()))` après `count()` dans `CommandesParMinute`. Combien de résultats par client et par minute obtenez-vous maintenant, et quand ?

---

## Option Docker

Les applications de la partie B tournent sur votre machine : avec le cluster Docker de l'atelier 1, elles se connectent par les ports publiés (`localhost:9092`…), sans aucun changement.

L'application WordCount de la partie A fait partie de l'image `apache/kafka`. Lancez-la dans un conteneur, en lui indiquant l'adresse interne des brokers dans un fichier de propriétés :

```bash
docker exec -it kafka-1 bash -c '
  echo "bootstrap.servers=kafka-1:19092,kafka-2:19092,kafka-3:19092" > /tmp/wordcount.properties
  /opt/kafka/bin/kafka-run-class.sh org.apache.kafka.streams.examples.wordcount.WordCountDemo /tmp/wordcount.properties'
```

L'état local est alors dans le répertoire `/tmp/kafka-streams` **du conteneur**.

---

## Erreurs fréquentes

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| Le consumer console affiche des caractères illisibles à la place des nombres | Les valeurs sont des `Long` ou des `Double` binaires. | `--formatter-property value.deserializer=org.apache.kafka.common.serialization.LongDeserializer` (ou `DoubleDeserializer`). |
| L'application reste en état `REBALANCING` | Topic d'entrée absent, ou cluster injoignable. | Créez les topics (`./scripts/01_creer_topics.sh`) ; vérifiez les journaux. |
| `MissingSourceTopicException` | Un topic d'entrée n'existe pas. | Créez-le avant de lancer l'application. |
| Erreur de verrou sur le répertoire d'état (`LockException`, `Failed to lock the state directory`) | Deux instances de la même application sur la même machine, avec le même `state.dir`. | Donnez un répertoire à chaque instance (`STATE_DIR=/tmp/kafka-streams-2` dans cet atelier). |
| L'outil de réinitialisation refuse de s'exécuter | L'application tourne encore : son groupe a des membres actifs. | Arrêtez toutes les instances, puis relancez l'outil. |
| Après réinitialisation, les compteurs ne repartent pas de zéro | L'état local n'a pas été supprimé. | `rm -rf /tmp/kafka-streams/<application.id>` avant de relancer. |
| Les mises à jour arrivent par paquets, et certaines valeurs intermédiaires manquent | Le cache des state stores regroupe les mises à jour d'une même clé. | Normal en production ; dans cet atelier, `statestore.cache.max.bytes=0` le désactive. |
| Commandes comptées deux fois après un plantage (Python) | Garantie « au moins une fois » : un lot retraité. | Utilisez les transactions (`filtre_exactly_once.py`), ou `exactly_once_v2` en Java. |
| `kafka-consumer-groups.sh` ne trouve plus le groupe d'une application | Elle utilise le protocole `group.protocol=streams`. | Utilisez `kafka-streams-groups.sh`. |
| `--formatter-property` refusé | Version de Kafka antérieure à 4.2. | Utilisez l'ancien nom de l'option, `--property`. |

---

## Résumé

- Le traitement de flux lit, transforme et écrit **en continu** : c'est le schéma **consume-transform-produce**.
- Un **KStream** est une suite d'événements ; une **KTable** garde la dernière valeur de chaque clé, comme un topic compacté.
- Les traitements **sans état** traitent chaque message seul ; les traitements **avec état** ont besoin d'une mémoire : le **state store**, sauvegardé dans un **topic changelog**.
- Une application Kafka Streams crée un **groupe** (son `application.id`), des **topics internes** (changelog, repartition) et un **état local**. Elle se **met à l'échelle** en lançant d'autres instances : les tâches et leur état se répartissent automatiquement.
- Après un redémarrage, l'état est conservé ; s'il est perdu, il est **reconstruit** depuis le topic changelog.
- **Réinitialiser** une application : outil `kafka-streams-application-reset.sh`, plus suppression de l'état local.
- **Au moins une fois** : valider les offsets après l'écriture des résultats. **Exactement une fois** : résultats et offsets dans une même **transaction**, lus en `read_committed`.

## Questions de vérification

1. Quelle est la différence entre un KStream et une KTable ? Donnez un exemple de chaque dans la boutique.
2. Pourquoi WordCount crée-t-il un topic de repartition, alors que `StatistiquesClients` n'en crée pas ?
3. L'état local d'une application est supprimé. Les compteurs repartent-ils de zéro au redémarrage ? Pourquoi ?
4. Que fait `kafka-streams-application-reset.sh`, et que faut-il faire en plus ?
5. Dans un traitement consume-transform-produce, pourquoi valider les offsets **après** l'écriture des résultats ? Quel problème reste-t-il, et comment le résoudre ?

<details>
<summary>Réponses</summary>

1. Un KStream est une suite d'événements indépendants : les commandes. Une KTable garde la dernière valeur de chaque clé : le nombre de commandes de chaque client, le stock de chaque produit.
2. WordCount regroupe par **mot**, une autre clé que celle du message : il faut redistribuer les messages pour qu'un même mot soit compté au même endroit. `StatistiquesClients` regroupe par la clé existante, le client (`groupByKey`) : les commandes d'un client sont déjà dans la même partition.
3. Non : l'état est reconstruit en relisant le topic changelog, qui contient la dernière valeur de chaque compteur.
4. Il replace les offsets du groupe au début des topics d'entrée et supprime les topics internes. Il faut en plus supprimer l'état local, et éventuellement vider les topics de sortie.
5. Si l'on validait avant, une panne entre la validation et l'écriture ferait perdre des résultats. En validant après, on ne perd rien, mais un lot peut être retraité : des doublons. On les évite avec les transactions : résultats et offsets validés ensemble (exactement une fois).

</details>

## Bonus

### Bonus 1 — Interroger l'état d'une application

Avec Kafka Streams, les state stores peuvent être **interrogés** directement par l'application (*interactive queries*) : `application.store(StoreQueryParameters.fromNameAndType("nb-par-client", QueryableStoreTypes.keyValueStore()))`. Ajoutez à `StatistiquesClients` un thread qui affiche toutes les 10 secondes le contenu du store `nb-par-client`. Avec deux instances, que voit chacune ?

### Bonus 2 — Le protocole streams avec vos applications

Ajoutez `group.protocol=streams` à la configuration de `StatistiquesClients` (après avoir supprimé son groupe classique, application arrêtée). Lancez deux instances et observez la répartition des tâches avec `kafka-streams-groups.sh --describe --group statistiques-clients --members`.

### Bonus 3 — Pour le projet Vélib

Le projet final calcule en continu des indicateurs sur les stations de vélos. Avec ce que vous avez vu, comment obtiendriez-vous :

- la liste des stations **vides** (aucun vélo disponible), mise à jour en continu ?
- le nombre moyen de vélos disponibles par station sur des fenêtres de 5 minutes ?
- les stations dont le nombre de vélos a baissé de plus de 50 % en 10 minutes ?

Pour chaque indicateur, dites s'il s'agit d'un traitement sans état, avec état, ou par fenêtre.

---

*Atelier suivant : **Atelier 9 — Monitoring et consumer lag**.*

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur.*
