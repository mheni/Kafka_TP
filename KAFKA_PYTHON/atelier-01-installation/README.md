# Atelier 1 — Installer Apache Kafka 4.x en mode KRaft sur Ubuntu

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](../LICENCE.md)).

| Durée | Niveau | Chapitre du cours | Version Python |
| --- | --- | --- | --- |
| 2 h (1 h 30 de commandes + 30 min de code) | Débutant | Chapitre 3 : architecture KRaft, installation | Python 3 · confluent-kafka 2.16 |

## Objectifs

À la fin de cet atelier, vous saurez :

1. Expliquer le rôle d'un **broker**, d'un **contrôleur** et du **quorum KRaft**.
2. Installer Java 17 et Apache Kafka 4.4 sur Ubuntu.
3. Démarrer un nœud Kafka unique, puis un **cluster de 3 nœuds** sur une même machine.
4. Vérifier qu'un cluster est en bonne santé (quorum, nœuds, topic répliqué).
5. Vous connecter au cluster depuis une application Python.

## Prérequis

- Ubuntu 22.04 ou 24.04 : machine virtuelle, poste Linux ou WSL2 sous Windows.
- 4 Go de mémoire au minimum (8 Go conseillés pour le cluster de 3 nœuds), 10 Go de disque libre.
- Un compte avec les droits `sudo` et un accès à Internet.
- Savoir ouvrir un terminal, se déplacer dans les dossiers (`cd`, `ls`) et éditer un fichier (`nano`).

> **Vous préférez Docker ?** Les étapes 4 à 7 (cluster de 3 nœuds) ont un équivalent Docker en fin d'atelier, dans la section [Option Docker](#option-docker). L'installation manuelle reste recommandée : elle fait comprendre ce que Docker cache.

## Déroulé

| Partie | Contenu | Durée |
| --- | --- | --- |
| Notions | Le vocabulaire indispensable | 10 min |
| Partie A | Commandes natives : installer, démarrer, vérifier, arrêter | 1 h 20 |
| Partie B | Code Python : se connecter et envoyer un premier message | 30 min |
| Fin | Erreurs fréquentes, résumé, questions, bonus | — |

Tous les scripts cités se trouvent dans le dossier [`scripts/`](scripts/) de l'atelier. Vous pouvez taper les commandes une à une (recommandé la première fois) ou lancer les scripts.

---

## Les notions à connaître

Lisez ce tableau avant de commencer : chaque terme sera utilisé dans l'atelier.

| Notion | Explication |
| --- | --- |
| **Message** (ou *record*) | L'unité de donnée échangée : une clé (facultative), une valeur, un horodatage. Par exemple, l'état d'une station de vélos. |
| **Topic** | Un flux de messages portant un nom, par exemple `commandes`. C'est l'équivalent d'une table, mais en ajout seul : on ne modifie jamais un message écrit. |
| **Partition** | Un topic est découpé en partitions pour répartir la charge. L'ordre des messages est garanti à l'intérieur d'une partition. Détaillé dans l'atelier 2. |
| **Broker** | Un serveur Kafka qui **stocke les partitions** et répond aux applications (producers et consumers). |
| **Contrôleur** (*controller*) | Un serveur Kafka qui **gère les métadonnées** du cluster : liste des topics, des partitions, quel broker est leader de quoi. |
| **Nœud combiné** | Un même processus Kafka qui joue les deux rôles, broker et contrôleur. Pratique pour un TP ; en production, on sépare les rôles. |
| **KRaft** | Le mode de fonctionnement de Kafka depuis la version 4.0 : les métadonnées sont gérées par Kafka lui-même grâce au protocole de consensus Raft. L'ancien composant ZooKeeper n'existe plus. |
| **Quorum** | L'ensemble des contrôleurs qui votent. Une décision est valide si la **majorité** est d'accord : avec 3 contrôleurs, il en faut 2. Le cluster survit donc à la perte d'un contrôleur. |
| **Contrôleur actif** (*leader*) | Parmi les contrôleurs, un seul est actif et écrit les métadonnées ; les autres les recopient et prennent le relais en cas de panne. |
| **`__cluster_metadata`** | Le topic interne où le contrôleur actif écrit chaque changement de métadonnées (création de topic, panne d'un broker…). |
| **Identifiant de cluster** (*cluster ID*) | Un identifiant unique généré une fois. Tous les nœuds d'un même cluster doivent le partager, sinon ils refusent de se parler. |
| **`node.id`** | Le numéro unique de chaque nœud dans le cluster (1, 2, 3). |
| **Listener** | Un port sur lequel le nœud écoute. Ici, deux par nœud : `PLAINTEXT` pour les applications et `CONTROLLER` pour le dialogue entre contrôleurs. |
| **`advertised.listeners`** | L'adresse que le nœud **donne aux clients** pour qu'ils se reconnectent à lui. Une erreur ici est la cause la plus fréquente de « je n'arrive pas à me connecter ». |
| **Bootstrap server** | L'adresse d'un nœud quelconque utilisée par un client pour entrer dans le cluster. Le client y récupère la liste de tous les nœuds, puis se connecte à ceux dont il a besoin. |
| **`log.dirs`** | Le dossier où le nœud stocke ses données. Attention, chez Kafka, « log » signifie le journal des messages, pas les journaux d'erreurs. |
| **Formatage** | L'initialisation du dossier de données d'un nœud avec l'identifiant de cluster. Obligatoire avant le premier démarrage. |

**Le cluster que vous allez construire** (3 nœuds sur votre machine) :

```
                         Votre machine Ubuntu
 ┌────────────────────────────────────────────────────────────────┐
 │                                                                │
 │   Nœud 1 (node.id=1)     Nœud 2 (node.id=2)    Nœud 3 (node.id=3)
 │   broker + contrôleur    broker + contrôleur   broker + contrôleur
 │   clients : 9092         clients : 9192        clients : 9292
 │   contrôleur : 9093      contrôleur : 9193     contrôleur : 9293
 │   ~/kafka-data/node-1    ~/kafka-data/node-2   ~/kafka-data/node-3
 │          ▲                      ▲                     ▲        │
 │          └──────── quorum KRaft (vote à la majorité) ─┘        │
 └────────────────────────────────────────────────────────────────┘
        ▲
        │  bootstrap.servers=localhost:9092
   Vos applications (console, Python)
```

---

## Partie A — Commandes natives

### Étape 1 — Installer Java 17

Kafka est écrit en Java : il a besoin d'une machine virtuelle Java (JVM) pour fonctionner. Depuis Kafka 4.0, les serveurs exigent **Java 17 ou plus** (Java 8 et 11 ne sont plus acceptés).

```bash
# 1. Mettre à jour la liste des paquets disponibles
sudo apt update

# 2. Installer le kit de développement Java 17 (OpenJDK)
sudo apt install -y openjdk-17-jdk

# 3. Vérifier la version installée
java -version
```

- `apt update` rafraîchit le catalogue des logiciels ; `apt install -y` installe sans demander de confirmation.
- `openjdk-17-jdk` contient la JVM et les outils de compilation (utiles pour la version Java des ateliers).

**Ce que vous devez voir** (le numéro exact peut varier) :

```
openjdk version "17.0.x" ...
OpenJDK Runtime Environment ...
```

> Script équivalent : `./scripts/01_installer_java.sh`

### Étape 2 — Télécharger et installer Kafka

Kafka est distribué sous forme d'une archive à décompresser : pas d'installateur, pas de service système. On l'installe dans le dossier personnel `~/kafka`.

```bash
# 1. Télécharger l'archive de Kafka 4.4.0 (compilée pour Scala 2.13)
cd /tmp
wget https://archive.apache.org/dist/kafka/4.4.0/kafka_2.13-4.4.0.tgz

# 2. Décompresser l'archive
tar -xzf kafka_2.13-4.4.0.tgz

# 3. La déplacer dans votre dossier personnel, sous le nom "kafka"
mv kafka_2.13-4.4.0 ~/kafka

# 4. Ajouter les commandes Kafka au PATH (pour les taper sans chemin complet)
echo 'export KAFKA_HOME=$HOME/kafka' >> ~/.bashrc
echo 'export PATH="$KAFKA_HOME/bin:$PATH"' >> ~/.bashrc
source ~/.bashrc

# 5. Vérifier
kafka-topics.sh --version
```

- `wget` télécharge un fichier depuis Internet. Le nom `kafka_2.13-4.4.0` signifie : Kafka version 4.4.0, compilé avec Scala 2.13.
- `tar -xzf` décompresse une archive `.tgz` (`x` extraire, `z` format gzip, `f` fichier).
- Le fichier `~/.bashrc` est lu à chaque ouverture de terminal : on y ajoute la variable `KAFKA_HOME` et le dossier `bin/` de Kafka au `PATH`. `source ~/.bashrc` l'applique tout de suite.

**Ce que vous devez voir** : `4.4.0`.

Prenez une minute pour explorer le dossier installé :

```bash
ls ~/kafka
ls ~/kafka/bin | head -20
ls ~/kafka/config
```

| Dossier | Contenu |
| --- | --- |
| `bin/` | Les commandes : `kafka-server-start.sh`, `kafka-topics.sh`, `kafka-console-producer.sh`… |
| `config/` | Les fichiers de configuration, dont `server.properties` (un nœud combiné prêt à l'emploi). |
| `libs/` | Les bibliothèques Java de Kafka. |
| `logs/` | Créé au premier démarrage : les journaux applicatifs (`server.log`…). |

> Script équivalent : `./scripts/02_installer_kafka.sh`

### Étape 3 — Premier démarrage : un nœud unique

On commence par le plus simple : un seul nœud qui joue tous les rôles.

#### 3.1 Lire la configuration

```bash
cd ~/kafka
grep -E '^(process.roles|node.id|controller.quorum|listeners|advertised.listeners|log.dirs)' config/server.properties
```

`grep -E` n'affiche que les lignes qui commencent par ces mots-clés :

| Ligne | Signification |
| --- | --- |
| `process.roles=broker,controller` | Le nœud est à la fois broker et contrôleur (nœud combiné). |
| `node.id=1` | Son identifiant. |
| `controller.quorum.bootstrap.servers=localhost:9093` | Où trouver le quorum de contrôleurs : ici, lui-même. |
| `listeners=PLAINTEXT://:9092,CONTROLLER://:9093` | Il écoute les clients sur 9092 et les contrôleurs sur 9093. |
| `advertised.listeners=PLAINTEXT://localhost:9092,...` | L'adresse donnée aux clients. |
| `log.dirs=/tmp/kraft-combined-logs` | Le dossier des données. |

Le dossier `/tmp` est vidé à chaque redémarrage de la machine : vos topics disparaîtraient. On le remplace par un dossier durable :

```bash
mkdir -p ~/kafka-data/single
sed -i "s|^log.dirs=.*|log.dirs=$HOME/kafka-data/single|" config/server.properties
grep '^log.dirs' config/server.properties
```

`sed -i` modifie le fichier sur place : il remplace la ligne qui commence par `log.dirs=` par la nouvelle valeur.

#### 3.2 Générer l'identifiant du cluster et formater le stockage

```bash
# Générer un identifiant unique et le garder dans une variable
KAFKA_CLUSTER_ID="$(kafka-storage.sh random-uuid)"
echo $KAFKA_CLUSTER_ID

# Formater le dossier de données avec cet identifiant
kafka-storage.sh format --standalone -t $KAFKA_CLUSTER_ID -c config/server.properties
```

- `random-uuid` génère un identifiant aléatoire de 22 caractères, par exemple `Nk018hRAQFytWskYqtQduw`.
- `format` écrit cet identifiant dans le dossier `log.dirs` (fichier `meta.properties`). Sans formatage, le nœud refuse de démarrer.
- `--standalone` indique que ce contrôleur forme à lui seul le quorum (un seul votant).
- `-t` donne l'identifiant de cluster, `-c` le fichier de configuration.

**Ce que vous devez voir** : une ligne indiquant que le dossier `~/kafka-data/single` a été formaté.

#### 3.3 Démarrer le nœud

```bash
kafka-server-start.sh config/server.properties
```

Le nœud démarre au premier plan : le terminal affiche ses journaux et reste occupé.

**Ce que vous devez voir** : après quelques secondes, une ligne contenant `Kafka Server started`.

#### 3.4 Premier test : créer un topic, écrire, lire

Ouvrez un **deuxième terminal** (le premier est occupé par le serveur).

```bash
# Créer un topic nommé "bonjour"
kafka-topics.sh --create --topic bonjour --bootstrap-server localhost:9092

# Lister les topics du cluster
kafka-topics.sh --list --bootstrap-server localhost:9092
```

- `--bootstrap-server localhost:9092` : l'adresse du nœud à contacter. Toutes les commandes Kafka 4.x l'utilisent (l'ancienne option `--zookeeper` n'existe plus).

Écrivez des messages avec le **producer console** :

```bash
kafka-console-producer.sh --topic bonjour --bootstrap-server localhost:9092
```

Le curseur `>` attend vos messages : tapez quelques lignes, chacune devient un message. Par exemple `Bonjour Kafka`, puis `Mon premier message`. Quittez avec `Ctrl+C`.

Lisez-les avec le **consumer console** :

```bash
kafka-console-consumer.sh --topic bonjour --from-beginning --bootstrap-server localhost:9092
```

- `--from-beginning` : lire depuis le premier message du topic. Sans cette option, le consumer n'affiche que les messages écrits **après** son lancement.

**Ce que vous devez voir** : vos messages, dans l'ordre où vous les avez tapés. Quittez avec `Ctrl+C`.

> **À retenir** : le consumer a lu les messages, mais ils sont toujours dans le topic. Relancez la même commande : ils s'affichent à nouveau. Kafka conserve les messages selon une durée de rétention (7 jours par défaut), qu'ils aient été lus ou non.

#### 3.5 Arrêter le nœud unique

Dans le premier terminal, tapez `Ctrl+C`. Le nœud s'arrête proprement (`shut down completed` dans les journaux).

> **Important** : ce nœud utilise les ports 9092 et 9093, les mêmes que le nœud 1 du cluster de l'étape 4. Il doit être arrêté avant de continuer.

### Étape 4 — Construire un cluster de 3 nœuds

#### 4.1 Pourquoi 3 nœuds ?

Un nœud unique est un **point de défaillance unique** : s'il tombe, tout s'arrête. Avec 3 nœuds :

- les données sont **répliquées** : chaque partition existe en 3 copies, sur 3 nœuds différents ;
- le quorum de contrôleurs garde la **majorité** (2 sur 3) si un nœud tombe : le cluster continue de fonctionner.

Pourquoi pas 2 ? Avec 2 contrôleurs, la majorité est 2 : la perte d'un seul bloque tout. Un quorum compte donc toujours un nombre **impair** de contrôleurs (3 ou 5).

#### 4.2 Préparer les 3 fichiers de configuration

Les 3 nœuds tournent sur la même machine : ils doivent donc avoir des **ports** et des **dossiers de données** différents. Lancez le script qui crée les 3 fichiers :

```bash
cd ~/kafka-ateliers/KAFKA_PYTHON/atelier-01-installation   # adaptez le chemin à votre copie du dépôt
./scripts/03_preparer_cluster.sh
cat ~/kafka/config/cluster/server-1.properties
```

Voici les lignes clés de `server-1.properties`, expliquées :

```properties
process.roles=broker,controller        # nœud combiné
node.id=1                              # identifiant unique : 1, 2 ou 3
controller.quorum.voters=1@localhost:9093,2@localhost:9193,3@localhost:9293
listeners=PLAINTEXT://:9092,CONTROLLER://:9093
advertised.listeners=PLAINTEXT://localhost:9092,CONTROLLER://localhost:9093
inter.broker.listener.name=PLAINTEXT   # listener utilisé entre brokers
controller.listener.names=CONTROLLER   # listener utilisé par les contrôleurs
listener.security.protocol.map=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT
log.dirs=/home/<vous>/kafka-data/node-1
num.partitions=3                       # partitions par défaut d'un nouveau topic
default.replication.factor=3           # copies par défaut de chaque partition
min.insync.replicas=2                  # copies minimales à jour pour accepter une écriture sûre
offsets.topic.replication.factor=3     # topic interne des offsets, répliqué 3 fois
```

- `controller.quorum.voters` liste les 3 votants du quorum au format `id@hôte:port`. Cette liste doit être **identique** sur les 3 nœuds. On parle de quorum **statique** : la liste est fixée dans la configuration.
- `min.insync.replicas` sera étudié en détail à l'atelier 3.

Ce qui change d'un nœud à l'autre :

| Paramètre | Nœud 1 | Nœud 2 | Nœud 3 |
| --- | --- | --- | --- |
| `node.id` | 1 | 2 | 3 |
| Port clients (`PLAINTEXT`) | 9092 | 9192 | 9292 |
| Port contrôleur (`CONTROLLER`) | 9093 | 9193 | 9293 |
| `log.dirs` | `~/kafka-data/node-1` | `~/kafka-data/node-2` | `~/kafka-data/node-3` |

Comparez vous-même deux fichiers :

```bash
diff ~/kafka/config/cluster/server-1.properties ~/kafka/config/cluster/server-2.properties
```

`diff` affiche uniquement les lignes différentes.

#### 4.3 Limiter la mémoire de chaque nœud

Par défaut, chaque nœud réserve 1 Go de mémoire : 3 Go pour le cluster. Sur un poste de formation, 512 Mo par nœud suffisent :

```bash
export KAFKA_HEAP_OPTS="-Xms512m -Xmx512m"
```

`-Xms` est la mémoire réservée au démarrage, `-Xmx` le maximum. Cette variable ne vaut que pour le terminal courant ; les scripts de l'atelier la définissent pour vous dans `scripts/env.sh`.

#### 4.4 Générer l'identifiant et formater les 3 nœuds

```bash
KAFKA_CLUSTER_ID="$(kafka-storage.sh random-uuid)"
echo $KAFKA_CLUSTER_ID

kafka-storage.sh format --cluster-id $KAFKA_CLUSTER_ID --config ~/kafka/config/cluster/server-1.properties
kafka-storage.sh format --cluster-id $KAFKA_CLUSTER_ID --config ~/kafka/config/cluster/server-2.properties
kafka-storage.sh format --cluster-id $KAFKA_CLUSTER_ID --config ~/kafka/config/cluster/server-3.properties
```

- On génère **un seul** identifiant, utilisé pour les 3 nœuds. Un identifiant différent sur un nœud l'empêcherait de rejoindre le cluster.
- Pas de `--standalone` ici : la liste des votants est déjà donnée par `controller.quorum.voters`.

**Ce que vous devez voir** : 3 lignes de formatage, une par dossier `node-1`, `node-2`, `node-3`.

> Script équivalent : `./scripts/04_formater_cluster.sh` (il mémorise l'identifiant dans `~/kafka-data/cluster.id`).

#### 4.5 Démarrer les 3 nœuds

Cette fois, on démarre les nœuds **en arrière-plan** avec l'option `-daemon`, pour garder le terminal libre :

```bash
mkdir -p ~/kafka-logs/node-1 ~/kafka-logs/node-2 ~/kafka-logs/node-3

LOG_DIR=~/kafka-logs/node-1 kafka-server-start.sh -daemon ~/kafka/config/cluster/server-1.properties
LOG_DIR=~/kafka-logs/node-2 kafka-server-start.sh -daemon ~/kafka/config/cluster/server-2.properties
LOG_DIR=~/kafka-logs/node-3 kafka-server-start.sh -daemon ~/kafka/config/cluster/server-3.properties
```

- `-daemon` : le nœud tourne en arrière-plan, la commande rend la main aussitôt.
- `LOG_DIR=...` placé devant la commande définit une variable pour cette commande seulement : chaque nœud écrit ses journaux applicatifs dans son propre dossier. Sans cela, les 3 nœuds écriraient dans le même `~/kafka/logs/server.log`.

Suivez le démarrage du nœud 1 :

```bash
tail -f ~/kafka-logs/node-1/server.log
```

**Ce que vous devez voir** : `Kafka Server started`. Quittez `tail` avec `Ctrl+C` (le nœud, lui, continue de tourner).

> Script équivalent : `./scripts/05_demarrer_cluster.sh`

#### 4.6 Vérifier le cluster

**Les processus et les ports :**

```bash
pgrep -af 'config/cluster/server'
ss -ltn | grep -E ':9(0|1|2)9(2|3) '
```

- `pgrep -af` liste les processus dont la ligne de commande contient le motif, avec leur PID (numéro de processus).
- `ss -ltn` liste les ports en écoute ; on filtre ceux de Kafka.

**Ce que vous devez voir** : 3 processus et 6 ports (9092, 9093, 9192, 9193, 9292, 9293).

**L'identifiant du cluster :**

```bash
kafka-cluster.sh cluster-id --bootstrap-server localhost:9092
```

**Ce que vous devez voir** : `Cluster ID: ` suivi de l'identifiant généré à l'étape 4.4.

**L'état du quorum KRaft** (la commande la plus importante de cet atelier) :

```bash
kafka-metadata-quorum.sh --bootstrap-server localhost:9092 describe --status
```

**Exemple de résultat** (vos valeurs seront différentes, et la présentation peut légèrement varier selon la version) :

```
ClusterId:              Nk018hRAQFytWskYqtQduw
LeaderId:               2
LeaderEpoch:            1
HighWatermark:          512
MaxFollowerLag:         0
MaxFollowerLagTimeMs:   0
CurrentVoters:          [{"id": 1, ...}, {"id": 2, ...}, {"id": 3, ...}]
CurrentObservers:       []
```

| Champ | Ce qu'il faut vérifier |
| --- | --- |
| `LeaderId` | Le contrôleur actif. Il doit y en avoir **un seul**. |
| `LeaderEpoch` | Le numéro du « mandat » du leader : il augmente à chaque nouvelle élection. |
| `HighWatermark` | La position du journal de métadonnées validée par la majorité. |
| `MaxFollowerLag` | Le retard du contrôleur le plus en retard : il doit être proche de 0. |
| `CurrentVoters` | Les 3 votants du quorum : `id` 1, 2 et 3. |
| `CurrentObservers` | Les nœuds qui lisent les métadonnées sans voter (brokers purs). Vide ici, car nos 3 nœuds sont tous votants. |

Le détail par nœud :

```bash
kafka-metadata-quorum.sh --bootstrap-server localhost:9092 describe --replication
```

Une ligne par nœud, avec son statut `Leader` ou `Follower` et son retard (`Lag`).

> Script équivalent : `./scripts/06_verifier_cluster.sh` (enchaîne toutes ces vérifications).

### Étape 5 — Créer un topic répliqué et tester le cluster

```bash
kafka-topics.sh --create --topic atelier1-test \
  --partitions 3 --replication-factor 3 \
  --bootstrap-server localhost:9092

kafka-topics.sh --describe --topic atelier1-test --bootstrap-server localhost:9092
```

- `--partitions 3` : le topic est découpé en 3 partitions.
- `--replication-factor 3` : chaque partition existe en 3 copies, une par nœud.
- Le `\` en fin de ligne permet de couper une longue commande sur plusieurs lignes.

**Exemple de résultat** :

```
Topic: atelier1-test  TopicId: ...  PartitionCount: 3  ReplicationFactor: 3  Configs: min.insync.replicas=2
    Topic: atelier1-test  Partition: 0  Leader: 2  Replicas: 2,3,1  Isr: 2,3,1
    Topic: atelier1-test  Partition: 1  Leader: 3  Replicas: 3,1,2  Isr: 3,1,2
    Topic: atelier1-test  Partition: 2  Leader: 1  Replicas: 1,2,3  Isr: 1,2,3
```

| Colonne | Signification |
| --- | --- |
| `Leader` | Le nœud qui reçoit les écritures et sert les lectures pour cette partition. |
| `Replicas` | Les nœuds qui détiennent une copie de la partition. |
| `Isr` (*in-sync replicas*) | Les copies à jour. Quand tout va bien, `Isr` = `Replicas`. |

Des colonnes `Elr` et `LastKnownElr` peuvent aussi apparaître : elles concernent un mécanisme avancé de Kafka 4 et seront ignorées ici.

**Ce que vous devez observer** : les leaders sont répartis sur les 3 nœuds. Kafka équilibre la charge.

**Le test « un nœud suffit pour entrer dans le cluster »** : écrivez via le nœud 1, lisez via le nœud 3.

```bash
# Terminal 1 : écrire via le nœud 1 (port 9092)
kafka-console-producer.sh --topic atelier1-test --bootstrap-server localhost:9092

# Terminal 2 : lire via le nœud 3 (port 9292)
kafka-console-consumer.sh --topic atelier1-test --from-beginning --bootstrap-server localhost:9292
```

**Ce que vous devez voir** : les messages tapés dans le terminal 1 apparaissent dans le terminal 2. Le consumer s'est connecté au nœud 3, a récupéré la liste de tous les nœuds, puis a lu chaque partition auprès de son leader.

### Étape 6 — Aperçu de la tolérance aux pannes

L'atelier 3 étudiera les pannes en détail ; voici un premier aperçu. Laissez le consumer de l'étape 5 ouvert.

```bash
# 1. Trouver le PID du nœud 3
pgrep -f 'config/cluster/server-3.properties'

# 2. Arrêter ce nœud seulement (remplacez <PID> par le numéro obtenu)
kill <PID>
```

`kill` envoie au processus le signal d'arrêt propre (SIGTERM). On cible le nœud par son PID, car la commande `kafka-server-stop.sh` arrête **tous** les nœuds Kafka de la machine.

> Script équivalent : `./scripts/07_arreter_noeud.sh 3`

Observez le cluster :

```bash
kafka-metadata-quorum.sh --bootstrap-server localhost:9092 describe --status
kafka-topics.sh --describe --topic atelier1-test --bootstrap-server localhost:9092
```

**Ce que vous devez observer** :

- le quorum fonctionne toujours : 2 votants sur 3 forment la majorité. Si le nœud 3 était le contrôleur actif, un autre a été élu et `LeaderEpoch` a augmenté ;
- le nœud 3 a disparu des colonnes `Isr` ; les partitions qu'il dirigeait ont un nouveau leader ;
- dans le terminal du producer, vous pouvez toujours écrire, et le consumer reçoit toujours les messages.

Redémarrez le nœud 3 et vérifiez qu'il revient dans les `Isr` :

```bash
LOG_DIR=~/kafka-logs/node-3 kafka-server-start.sh -daemon ~/kafka/config/cluster/server-3.properties
sleep 10
kafka-topics.sh --describe --topic atelier1-test --bootstrap-server localhost:9092
```

### Étape 7 — Arrêter proprement le cluster

```bash
./scripts/08_arreter_cluster.sh
```

Le script arrête les nœuds un par un. Vous pouvez aussi utiliser `kafka-server-stop.sh`, qui arrête tous les nœuds Kafka de la machine d'un coup.

Pour la suite de la formation, le cluster se redémarre avec `./scripts/05_demarrer_cluster.sh` : il retrouve ses topics et ses messages, car les données sont dans `~/kafka-data`.

### Récapitulatif des commandes natives

| Besoin | Commande |
| --- | --- |
| Générer un identifiant de cluster | `kafka-storage.sh random-uuid` |
| Formater un nœud (quorum statique) | `kafka-storage.sh format --cluster-id <ID> --config <fichier>` |
| Formater un nœud unique | `kafka-storage.sh format --standalone -t <ID> -c <fichier>` |
| Démarrer un nœud au premier plan | `kafka-server-start.sh <fichier>` |
| Démarrer un nœud en arrière-plan | `LOG_DIR=<dossier> kafka-server-start.sh -daemon <fichier>` |
| Identifiant du cluster | `kafka-cluster.sh cluster-id --bootstrap-server localhost:9092` |
| État du quorum | `kafka-metadata-quorum.sh --bootstrap-server localhost:9092 describe --status` |
| Détail du quorum par nœud | `kafka-metadata-quorum.sh --bootstrap-server localhost:9092 describe --replication` |
| Créer / décrire un topic | `kafka-topics.sh --create` / `--describe --topic <nom> --bootstrap-server ...` |
| Écrire / lire en console | `kafka-console-producer.sh` / `kafka-console-consumer.sh --from-beginning` |
| Arrêter un seul nœud | `kill <PID>` (PID trouvé avec `pgrep -f server-N.properties`) |
| Arrêter tous les nœuds | `kafka-server-stop.sh` |

---

## Partie B — Code Python

Vous allez faire par le code ce que vous venez de faire en ligne de commande : vous connecter au cluster, l'inspecter, puis envoyer et relire un message. Le cluster de 3 nœuds doit être **démarré** (`./scripts/05_demarrer_cluster.sh`).

### B.1 Préparer l'environnement Python

```bash
# 1. Installer Python 3, pip et le module des environnements virtuels
sudo apt install -y python3 python3-pip python3-venv

# 2. Créer un environnement virtuel dans le dossier KAFKA_PYTHON (une seule fois)
cd ~/kafka-ateliers/KAFKA_PYTHON
python3 -m venv .venv

# 3. L'activer (à refaire dans chaque nouveau terminal)
source .venv/bin/activate

# 4. Installer la bibliothèque Kafka
pip install -r requirements.txt
```

- Un **environnement virtuel** (*venv*) est un dossier qui contient un Python et ses bibliothèques, isolés du reste du système. On évite ainsi les conflits de versions. Quand il est actif, le nom `(.venv)` apparaît au début de la ligne de commande.
- `requirements.txt` liste les bibliothèques du projet. Ici, une seule : **`confluent-kafka`**, la bibliothèque cliente Kafka la plus utilisée en Python. Elle repose sur `librdkafka`, un client écrit en C, rapide et maintenu au rythme de Kafka.

Vérifiez l'installation :

```bash
python -c "import confluent_kafka; print(confluent_kafka.version())"
```

> Votre dépôt contient peut-être d'anciens TP écrits avec la bibliothèque `kafka-python`. Les ateliers utilisent `confluent-kafka`, mieux adaptée à Kafka 4.x. Le style de code est très proche.

### B.2 Inspecter le cluster : `verifier_cluster.py`

Fichier : [`verifier_cluster.py`](verifier_cluster.py)

Ce programme utilise l'**AdminClient**, la partie de la bibliothèque qui administre le cluster (topics, groupes, configuration). Les points clés du code :

```python
# 1. La configuration : un simple dictionnaire
admin = AdminClient({"bootstrap.servers": "localhost:9092,localhost:9192,localhost:9292"})

# 2. Les appels sont asynchrones : ils renvoient un "future" ; .result() attend la réponse
cluster = admin.describe_cluster(request_timeout=10).result()
cluster.cluster_id       # l'identifiant du cluster
cluster.nodes            # la liste des nœuds

# 3. La liste des topics et de leurs partitions
metadonnees = admin.list_topics(timeout=10)
```

| Notion | Explication |
| --- | --- |
| `bootstrap.servers` | La liste des nœuds par lesquels entrer dans le cluster. On en donne plusieurs : si le premier est arrêté, le client essaie le suivant. |
| `AdminClient` | Le client d'administration de Kafka. |
| *Future* / `.result()` | Un résultat qui arrivera plus tard. `.result()` bloque le programme jusqu'à la réponse. |

La bibliothèque Python ne donne pas l'état détaillé du quorum KRaft : pour cela, on utilise la commande `kafka-metadata-quorum.sh` de la partie A. La version Java de l'atelier montre que l'API Java, elle, le permet.

Lancez-le (le venv doit être actif) :

```bash
cd ~/kafka-ateliers/KAFKA_PYTHON/atelier-01-installation
python verifier_cluster.py
```

**Exemple de résultat** :

```
=== Cluster ===
Identifiant du cluster : Nk018hRAQFytWskYqtQduw
Nœud contacté pour l'administration : id=3 (localhost:9292)
Nombre de nœuds (brokers) : 3
  - id=1 (localhost:9092)
  - id=2 (localhost:9192)
  - id=3 (localhost:9292)

=== Topics (2) ===
  - atelier1-test : 3 partition(s)
  - bonjour : 1 partition(s)
```

**Vérifiez** que l'identifiant est le même que celui de `kafka-cluster.sh cluster-id`. Le topic `bonjour` n'apparaît que si vous l'avez recréé sur le cluster.

### B.3 Envoyer et relire un message : `premier_message.py`

Fichier : [`premier_message.py`](premier_message.py)

Le programme envoie un message dans `atelier1-test`, affiche où il a été écrit, puis le relit.

**Côté producer :**

```python
def accuse_reception(erreur, message):          # appelée quand le broker a répondu
    print(message.partition(), message.offset())

producer = Producer({"bootstrap.servers": BOOTSTRAP})
producer.produce(TOPIC, value=texte.encode("utf-8"), on_delivery=accuse_reception)
producer.flush(10)
```

| Notion | Explication |
| --- | --- |
| Encodage en octets | Kafka ne transporte que des octets : on encode le texte avec `.encode("utf-8")` et le consumer le décode avec `.decode("utf-8")`. |
| `produce()` | Asynchrone : le message est déposé dans une file d'envoi, la fonction rend la main tout de suite. |
| *Callback* (`on_delivery`) | La fonction que la bibliothèque appelle quand le broker a répondu, avec une erreur ou la confirmation. |
| `flush()` | Attend que tous les messages en file soient envoyés et acquittés. Sans `flush()` avant la fin du programme, un message peut être perdu. |
| Offset | Le numéro d'ordre du message dans sa partition, attribué par le broker. |

**Côté consumer :**

```python
consumer = Consumer({
    "bootstrap.servers": BOOTSTRAP,
    "group.id": f"atelier1-{uuid.uuid4()}",
    "auto.offset.reset": "earliest",
})
consumer.subscribe([TOPIC])
message = consumer.poll(0.5)
```

| Notion | Explication |
| --- | --- |
| `group.id` | Le nom du **groupe de consumers**. Kafka mémorise, par groupe, jusqu'où il a lu. Un nom nouveau à chaque lancement signifie un groupe sans historique (atelier 4). |
| `auto.offset.reset=earliest` | Que faire quand le groupe n'a aucune position enregistrée : partir du début. C'est l'équivalent de `--from-beginning`. |
| `subscribe` | S'abonner à un ou plusieurs topics. |
| `poll` | Demander un message au cluster, en attendant au plus la durée indiquée (en secondes). Renvoie `None` s'il n'y a rien de nouveau. |
| `close()` | Quitter proprement le groupe. À toujours appeler en fin de programme. |

Lancez-le :

```bash
python premier_message.py
```

**Exemple de résultat** :

```
Message envoyé : "Bonjour depuis Python à 10:42:07"
  -> topic atelier1-test, partition 1, offset 4
Lecture du topic atelier1-test (10 secondes maximum)...
  lu : partition 0, offset 0 -> ...
  lu : partition 1, offset 4 -> Bonjour depuis Python à 10:42:07
Succès : le message envoyé a bien été relu.
```

Les messages de l'étape 5 s'affichent aussi, car le consumer lit depuis le début. Remarquez que la ligne `-> topic ...` s'affiche après `Message envoyé` : le callback n'est appelé que pendant `flush()`.

### B.4 Exercices

1. Lancez `premier_message.py` trois fois. Le message va-t-il toujours dans la même partition ? *(Non : sans clé, le producer répartit les messages entre les partitions. L'atelier 2 explique comment.)*
2. Arrêtez le nœud 1 (`./scripts/07_arreter_noeud.sh 1`), puis relancez `verifier_cluster.py`. Combien de nœuds sont affichés ? Le programme fonctionne-t-il encore, alors que `localhost:9092` est arrêté ? Pourquoi ?
3. Relancez-le avec un seul point d'entrée, celui du nœud arrêté : `KAFKA_BOOTSTRAP=localhost:9092 python verifier_cluster.py`. Que se passe-t-il ? Qu'en concluez-vous sur la valeur à donner à `bootstrap.servers` en production ?
4. Redémarrez le nœud 1 (`./scripts/05_demarrer_cluster.sh 1`).

---

## Option Docker

Docker permet de lancer le même cluster de 3 nœuds sans rien installer d'autre que Docker. Chaque nœud tourne dans un **conteneur** : un environnement isolé qui contient déjà Java et Kafka. Le fichier [`docker/docker-compose.yml`](docker/docker-compose.yml) décrit les 3 conteneurs ; **Docker Compose** les démarre ensemble.

**Installer Docker** (Ubuntu 24.04 ; pour une autre version, suivez la documentation officielle de Docker) :

```bash
sudo apt install -y docker.io docker-compose-v2
sudo usermod -aG docker $USER     # utiliser Docker sans sudo
newgrp docker                      # appliquer tout de suite (ou fermer la session)
docker --version
```

**Démarrer le cluster** :

```bash
cd docker
docker compose up -d
docker compose ps
```

- `up -d` crée et démarre les conteneurs en arrière-plan (*detached*).
- `ps` liste les conteneurs et leur état : les 3 doivent être `running`.

**Ce qui correspond à l'installation manuelle** :

| Installation manuelle | Docker Compose |
| --- | --- |
| `server-1.properties`, `node.id=1` | Service `kafka-1`, variable `KAFKA_NODE_ID: 1` |
| `controller.quorum.voters=...` | `KAFKA_CONTROLLER_QUORUM_VOTERS` |
| `kafka-storage.sh format` avec un identifiant commun | Variable `CLUSTER_ID`, l'image formate le stockage au premier démarrage |
| Ports 9092 / 9192 / 9292 | Mêmes ports, publiés sur votre machine (`ports:`) |

Chaque variable `KAFKA_XXX_YYY` de l'image `apache/kafka` devient le paramètre `xxx.yyy` du fichier de configuration. Les conteneurs ont deux listeners clients : `PLAINTEXT` (port 19092, pour le dialogue entre conteneurs) et `EXTERNAL` (ports 9092, 9192 et 9292, pour vos applications sur la machine).

**Lancer les commandes Kafka dans un conteneur** :

```bash
docker exec -it kafka-1 /opt/kafka/bin/kafka-metadata-quorum.sh \
  --bootstrap-server kafka-1:19092 describe --status

docker exec -it kafka-1 /opt/kafka/bin/kafka-topics.sh \
  --bootstrap-server kafka-1:19092 --create --topic atelier1-test --partitions 3 --replication-factor 3
```

`docker exec -it <conteneur> <commande>` exécute une commande dans le conteneur. Dans un conteneur, Kafka est installé dans `/opt/kafka`.

**Simuler une panne** : `docker stop kafka-3`, puis `docker start kafka-3`.

**Arrêter** : `docker compose stop` (garde les données) ou `docker compose down` (supprime les conteneurs et leurs données).

Le code de la partie B fonctionne sans modification : il se connecte à `localhost:9092,localhost:9192,localhost:9292`.

---

## Erreurs fréquentes

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| `kafka-topics.sh: command not found` | Le dossier `bin/` de Kafka n'est pas dans le `PATH`. | `source ~/.bashrc`, ou ouvrez un nouveau terminal. Vérifiez avec `echo $KAFKA_HOME`. |
| Kafka refuse de démarrer et parle de version de Java | Java 8 ou 11 est utilisé. | Installez Java 17 (étape 1) ; si plusieurs versions coexistent : `sudo update-alternatives --config java`. |
| `java.net.BindException: Address already in use` | Le port est déjà pris, souvent par le nœud unique de l'étape 3 resté allumé. | `ss -ltnp \| grep 9092` pour trouver le processus, puis arrêtez-le. |
| Le nœud refuse de démarrer : dossier non formaté | Le formatage a été oublié, ou fait avec un autre fichier de configuration. | Relancez `kafka-storage.sh format` avec le bon fichier. |
| Le formatage échoue : dossier déjà formaté | Le dossier contient déjà des données. | Pour repartir de zéro : `./scripts/09_reinitialiser_cluster.sh`, ou ajoutez `--ignore-formatted` pour garder les données. |
| Un nœud s'arrête aussitôt en signalant un identifiant de cluster différent | Les nœuds ont été formatés avec des identifiants différents. | Effacez les données (`09_reinitialiser_cluster.sh`) et reformatez les 3 nœuds avec **le même** identifiant. |
| `LeaderId: -1` ou le quorum ne répond pas | Moins de 2 contrôleurs démarrés : pas de majorité. | Vérifiez les processus (`pgrep -af server`) et lisez `~/kafka-logs/node-N/server.log`. |
| Le client se connecte, puis échoue sur une adresse inconnue | `advertised.listeners` annonce une adresse inaccessible pour le client. | Utilisez `localhost` en local, ou l'adresse IP de la machine si les clients sont ailleurs. |
| La machine rame, un nœud s'arrête sans message clair | Mémoire insuffisante pour 3 JVM. | `export KAFKA_HEAP_OPTS="-Xms512m -Xmx512m"` avant de démarrer (déjà fait par les scripts). |
| Le consumer console n'affiche rien | Il lit à partir de la fin du topic. | Ajoutez `--from-beginning`, ou écrivez de nouveaux messages pendant qu'il tourne. |
| Le code échoue au bout de plusieurs secondes (*timeout*) | Le cluster n'est pas démarré, ou `bootstrap.servers` est faux. | Vérifiez avec `./scripts/06_verifier_cluster.sh`. |

Le réflexe à prendre : en cas de problème, **lisez le journal du nœud**, `~/kafka-logs/node-N/server.log`. La cause y est presque toujours écrite.

---

## Résumé

- Kafka 4.x fonctionne en mode **KRaft** : plus de ZooKeeper, les métadonnées sont gérées par un **quorum de contrôleurs** qui vote à la majorité.
- Un **broker** stocke les données ; un **contrôleur** gère les métadonnées ; un **nœud combiné** fait les deux (bien pour un TP, déconseillé en production).
- Installer un nœud : configurer → **générer un identifiant** → **formater** → démarrer.
- Tous les nœuds d'un cluster partagent **le même identifiant de cluster**.
- Avec **3 contrôleurs**, le cluster survit à la perte d'un nœud (majorité 2 sur 3).
- `kafka-metadata-quorum.sh describe --status` est la commande de référence pour vérifier la santé du quorum.
- Un client n'a besoin que d'un nœud pour entrer dans le cluster (**bootstrap**), mais on en donne plusieurs pour résister à une panne.

## Questions de vérification

1. Quelle est la différence entre un broker et un contrôleur ?
2. Pourquoi tous les nœuds doivent-ils être formatés avec le même identifiant de cluster ?
3. Avec 5 contrôleurs, combien de pannes simultanées le quorum peut-il supporter ?
4. Pourquoi faut-il arrêter un seul nœud avec `kill <PID>` plutôt qu'avec `kafka-server-stop.sh` ?
5. Un consumer est lancé sans `--from-beginning` sur un topic qui contient déjà 10 messages. Qu'affiche-t-il ?

<details>
<summary>Réponses</summary>

1. Le broker stocke les partitions et sert les applications ; le contrôleur gère les métadonnées du cluster (topics, leaders, nœuds actifs).
2. L'identifiant prouve que les nœuds appartiennent au même cluster : un nœud formaté avec un autre identifiant refuse de le rejoindre.
3. Deux : la majorité de 5 est 3, donc 2 contrôleurs peuvent tomber.
4. `kafka-server-stop.sh` arrête tous les processus Kafka de la machine, donc les 3 nœuds à la fois.
5. Rien : il ne lit que les messages écrits après son lancement.

</details>

## Bonus

### Bonus 1 — Le quorum dynamique

Dans cet atelier, la liste des contrôleurs est fixée dans la configuration (`controller.quorum.voters`) : c'est un quorum **statique**. Kafka 4.x propose aussi un quorum **dynamique**, recommandé pour les nouveaux clusters, où l'on peut ensuite ajouter ou retirer des contrôleurs sans tout arrêter. Un quorum statique ne peut pas être converti en quorum dynamique : il faut repartir de zéro.

1. Réinitialisez le cluster : `./scripts/09_reinitialiser_cluster.sh`.
2. Dans les 3 fichiers `server-N.properties`, remplacez la ligne `controller.quorum.voters=...` par :
   ```properties
   controller.quorum.bootstrap.servers=localhost:9093,localhost:9193,localhost:9293
   ```
3. Générez un identifiant de cluster et un identifiant de **dossier** par contrôleur :
   ```bash
   KAFKA_CLUSTER_ID="$(kafka-storage.sh random-uuid)"
   D1="$(kafka-storage.sh random-uuid)"; D2="$(kafka-storage.sh random-uuid)"; D3="$(kafka-storage.sh random-uuid)"
   VOTANTS="1@localhost:9093:$D1,2@localhost:9193:$D2,3@localhost:9293:$D3"
   ```
4. Formatez les 3 nœuds avec la même liste de votants initiaux :
   ```bash
   for N in 1 2 3; do
     kafka-storage.sh format --cluster-id $KAFKA_CLUSTER_ID \
       --initial-controllers "$VOTANTS" --config ~/kafka/config/cluster/server-$N.properties
   done
   ```
5. Démarrez le cluster (`./scripts/05_demarrer_cluster.sh`) et comparez la sortie de `describe --status` avec celle du quorum statique : les votants affichent maintenant leur `directoryId`.

### Bonus 2 — Lire les métadonnées brutes

Le journal `__cluster_metadata` est stocké sur disque comme n'importe quelle partition. Listez son contenu :

```bash
ls ~/kafka-data/node-1/__cluster_metadata-0/
```

Les fichiers `.log` contiennent chaque changement de métadonnées. L'outil `kafka-dump-log.sh --cluster-metadata-decoder --files <fichier.log>` les rend lisibles : créez un topic, puis retrouvez l'enregistrement correspondant (`TopicRecord`).

---

*Atelier suivant : **Atelier 2 — Topics, partitions, réplication et clés**.*

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur.*
