# Atelier 8 — Traitement de flux

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](../LICENCE.md)).

| Durée | Niveau | Chapitre du cours | Version Python |
| --- | --- | --- | --- |
| 3 h (1 h de commandes + 2 h de code) | Intermédiaire à avancé (atelier complémentaire) | Chapitre 7 : traitement de flux, Kafka Streams | Python 3.10+ · confluent-kafka 2.16.2 |

## Objectifs

À la fin de cet atelier, vous saurez :

1. Expliquer ce qu'est le **traitement de flux** : lire un topic, transformer chaque message, écrire le résultat dans un autre topic, en continu.
2. Distinguer les traitements **sans état** (filtrer, enrichir) et **avec état** (compter, cumuler, fenêtres de temps).
3. Distinguer un **flux** (KStream : des événements) et une **table** (KTable : la dernière valeur de chaque clé).
4. Faire tourner une application **Kafka Streams** et observer ce qu'elle crée dans le cluster : groupe, topics internes, état local.
5. **Redémarrer** et **réinitialiser** une application de traitement de flux.
6. Écrire en Python des traitements **consume-transform-produce** : sans état, avec un état restauré au démarrage, et exactement une fois avec les transactions.
7. Choisir une **garantie de traitement** : au moins une fois, ou exactement une fois.

## Prérequis

- **Ateliers 1 à 4 terminés** : cluster démarré, notions de consumer group et d'offset.
- Atelier 3 : l'idempotence et les `acks`.
- Dans chaque terminal :

  ```bash
  export BS=localhost:9092,localhost:9192,localhost:9292
  cd ~/kafka-ateliers/KAFKA_PYTHON/atelier-08-streams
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
| Partie B | Code Python : consume-transform-produce sans état, avec état, puis avec transactions | 2 h |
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

## Partie B — Code Python : consume-transform-produce

Kafka Streams est une bibliothèque Java : elle n'existe pas en Python. En Python, on écrit le traitement de flux soi-même, avec un consumer et un producer `confluent-kafka`. C'est l'occasion de comprendre ce que Kafka Streams fait automatiquement : gérer l'état, le restaurer, et garantir un traitement exactement une fois.

### B.1 Les fichiers de l'atelier

| Fichier | Rôle |
| --- | --- |
| `transformations.py` | Les transformations, **sans aucun code Kafka** : lire une commande, la filtrer et l'enrichir, mettre à jour des statistiques. |
| `test_transformations.py` | Les tests de ces transformations, sans cluster. |
| `filtre_commandes.py` | Traitement **sans état**, au moins une fois. |
| `compteur_clients.py` | Traitement **avec état**, avec restauration de l'état au démarrage. |
| `filtre_exactly_once.py` | Traitement **exactement une fois**, avec les transactions Kafka. |

**Commencez par les tests** : ils tournent sans cluster.

```bash
cd ~/kafka-ateliers/KAFKA_PYTHON
source .venv/bin/activate
cd atelier-08-streams
python -m unittest -v test_transformations
```

**Ce que vous devez voir** : 4 tests, `OK`. Séparer les transformations du code Kafka permet de les tester facilement : c'est vrai quel que soit l'outil.

### B.2 Un traitement sans état : `filtre_commandes.py`

```python
while True:
    messages = consumer.consume(100, 1.0)                      # 1. CONSUME : un lot
    for m in messages:
        resultat = transformer(lire_commande(m.value()))       # 2. TRANSFORM
        if resultat is not None:
            producer.produce(SORTIE, key=m.key(), value=json.dumps(resultat))   # 3. PRODUCE
    producer.flush(30)                                         # 4. attendre l'écriture des résultats...
    consumer.commit(asynchronous=False)                        #    ... PUIS valider les offsets d'entrée
```

| Élément | Rôle |
| --- | --- |
| `consume(100, 1.0)` | Lit jusqu'à 100 messages, en attendant au plus 1 seconde. Traiter par lots est plus efficace que message par message. |
| `enable.auto.commit=False` | Les offsets ne sont validés qu'après l'écriture des résultats (atelier 4). |
| `flush()` puis `commit()` | L'ordre est essentiel : si l'on validait d'abord, une panne entre les deux perdrait des résultats. |
| `enable.idempotence=True` | Pas de doublon quand le producer renvoie un message après une erreur réseau (atelier 3). |
| Même clé en sortie | La commande garde son client comme clé : en sortie aussi, les commandes d'un client restent dans l'ordre, dans la même partition. |

**Lancez-le** (le générateur tourne dans un autre terminal) :

```bash
python filtre_commandes.py
```

**Ce que vous devez voir** : les commandes de 100 € ou plus, avec leur montant TTC, puis une ligne `[lot validé]` après chaque lot. Lisez le résultat :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-importantes-python --formatter-property print.key=true
```

**La garantie : au moins une fois.** Si le programme s'arrête brutalement après `flush()` mais avant `commit()`, le lot sera relu au redémarrage, et ses résultats écrits une deuxième fois : des **doublons** en sortie, mais aucune perte.

**À vous** : lancez une deuxième instance dans un autre terminal. Comment se partagent-elles le travail ? Vérifiez avec `kafka-consumer-groups.sh --describe --group filtre-python`.

### B.3 Un traitement avec état : `compteur_clients.py`

Compter les commandes de chaque client exige de **mémoriser** les compteurs : c'est l'état, ici un dictionnaire.

```python
etat = restaurer_etat()                       # relire le topic compacté stats-clients-python
...
stats = appliquer_commande(etat, client, commande)          # mettre à jour l'état
producer.produce(ETAT, key=client, value=json.dumps(stats))  # publier la nouvelle valeur
```

Un dictionnaire en mémoire disparaît à l'arrêt du programme. La solution est celle de Kafka Streams : chaque mise à jour est publiée dans un **topic compacté** (`stats-clients-python`), qui joue le rôle du topic changelog. Au démarrage, `restaurer_etat()` relit ce topic du début à la fin et reconstruit le dictionnaire.

| Élément de `restaurer_etat()` | Rôle |
| --- | --- |
| `get_watermark_offsets` | Donne, pour chaque partition, l'offset du prochain message à écrire : on sait ainsi où s'arrêter. |
| `assign(...)` avec `OFFSET_BEGINNING` | Lit les partitions choisies depuis le début, sans groupe de consumers (atelier 4). |
| `etat[cle] = valeur` | La dernière valeur d'une clé remplace les précédentes : exactement le principe d'une table. |

**Lancez-le**, laissez-le compter, arrêtez-le (`Ctrl+C`), puis relancez-le :

```bash
python compteur_clients.py
```

**Ce que vous devez voir** au redémarrage : `État restauré depuis stats-clients-python : 5 client(s)`, avec leurs compteurs, puis le comptage qui continue.

**Les limites de cette version**, que Kafka Streams règle pour vous :

- **Doublons de comptage** : une panne entre `flush()` et `commit()` fait recompter tout un lot. Ici, un doublon ne se voit pas : le compteur est simplement faux.
- **Plusieurs instances** : chaque instance restaure **tout** le topic, alors qu'elle ne traite que les clients de ses partitions. Il faudrait restaurer seulement les partitions reçues, à chaque rééquilibrage.
- **Taille de l'état** : tout est en mémoire. Kafka Streams utilise une base locale sur disque (RocksDB).

### B.4 Exactement une fois : `filtre_exactly_once.py`

Pour supprimer les doublons, l'écriture des résultats **et** la validation des offsets d'entrée doivent former un tout : une **transaction**.

```python
producer = Producer({..., "transactional.id": "eos-python-1"})
producer.init_transactions()
...
producer.begin_transaction()
for m in messages:
    producer.produce(SORTIE, ...)
producer.send_offsets_to_transaction(offsets, consumer.consumer_group_metadata())   # les offsets rejoignent la transaction
producer.commit_transaction()                                                     # tout, ou rien
```

| Élément | Rôle |
| --- | --- |
| `transactional.id` | L'identifiant stable du producer transactionnel. Il active automatiquement l'idempotence et `acks=all`. |
| `init_transactions()` | Enregistre le producer auprès du cluster. Une transaction laissée ouverte par une instance précédente de même identifiant est **annulée**, et cette instance est **évincée** (*fencing*) : elle ne pourra plus écrire. |
| `send_offsets_to_transaction` | Les offsets d'entrée sont validés **dans** la transaction, et non par `consumer.commit()`. |
| `commit_transaction()` / `abort_transaction()` | Valide ou annule tout : résultats et offsets. |
| `isolation.level=read_committed` | Un consumer ainsi configuré ne voit **que** les messages de transactions validées. Par défaut (`read_uncommitted`), il voit tout, y compris les messages de transactions annulées. |

**Le scénario** : une panne au milieu d'une transaction.

1. Lancez le programme avec une panne simulée pendant la 3e transaction :
   ```bash
   python filtre_exactly_once.py --panne 3
   ```
   **Ce que vous devez voir** : 2 transactions validées, puis `!! Panne simulée pendant la transaction 3` et l'arrêt du programme. Les résultats de la transaction 3 ont été **écrits** dans le topic, mais pas validés.

2. Lisez la sortie de deux façons, et comparez le nombre de messages :
   ```bash
   kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-importantes-eos --from-beginning \
     --timeout-ms 5000 | wc -l
   kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-importantes-eos --from-beginning \
     --timeout-ms 5000 --isolation-level read_committed | wc -l
   ```
   **Ce que vous devez voir** : un nombre plus petit, voire nul, avec `read_committed`. Les messages de la transaction 3 ne sont pas lisibles tant qu'elle n'est ni validée ni annulée : un consumer `read_committed` s'arrête devant eux.

3. Relancez le programme normalement :
   ```bash
   python filtre_exactly_once.py
   ```
   **Ce que vous devez voir** : `init_transactions()` annule la transaction 3 ; le lot correspondant est relu depuis les offsets validés et traité dans une nouvelle transaction.

4. Relancez les deux lectures de l'étape 2. Avec `read_committed`, chaque commande importante apparaît **une seule fois** ; avec `read_uncommitted`, les messages de la transaction annulée sont encore visibles, en double.

> Les garanties « exactement une fois » de Kafka couvrent ce qui se passe **dans Kafka** : lecture, écriture, offsets. Si le traitement envoie aussi un courriel ou écrit dans une base de données, ces effets-là peuvent être répétés.

### B.5 Ce que Kafka Streams apporte

| Besoin | En Python, à la main | Avec Kafka Streams (Java) |
| --- | --- | --- |
| Filtrer, enrichir | Une boucle consume-transform-produce | `filter`, `mapValues` |
| Mémoriser un état | Un dictionnaire, publié dans un topic compacté | `count`, `aggregate` et un state store |
| Restaurer l'état | Relire le topic soi-même | Automatique, depuis le topic changelog |
| Répartir le travail | Groupe de consumers, mais l'état ne suit pas les partitions | Automatique : l'état suit les tâches |
| Regrouper par une autre clé | Écrire soi-même un topic intermédiaire | `groupBy` crée le topic de repartition |
| Fenêtres de temps | À coder entièrement | `windowedBy(TimeWindows...)` |
| Exactement une fois | Transactions à gérer soi-même | `processing.guarantee=exactly_once_v2` |

Pour du traitement de flux plus riche en Python, il existe des bibliothèques dédiées (Quix Streams, Bytewax, ou PyFlink avec Apache Flink), qui reprennent ces principes.

### B.6 Exercices

1. **Fenêtres** : écrivez `commandes_par_minute.py`, qui compte les commandes de chaque client par minute. Clé de l'état : `(client, minute)`, avec `minute = m.timestamp()[1] // 60000` (horodatage du message, en millisecondes). Publiez chaque compteur avec la clé `"alice@14:05"`.
2. **Compteur exactement une fois** : rendez `compteur_clients.py` transactionnel, en vous inspirant de `filtre_exactly_once.py`. Pourquoi faut-il aussi lire `stats-clients-python` en `read_committed` dans `restaurer_etat()` ?
3. **Restauration par partition** : passez à `subscribe()` une fonction `on_assign`, appelée à chaque rééquilibrage, qui ne restaure que les clients des partitions reçues. Cela suppose que l'entrée et l'état aient le même nombre de partitions et le même partitionnement : pourquoi ?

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
