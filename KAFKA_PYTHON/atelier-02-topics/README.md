# Atelier 2 — Topics, partitions, réplication et clés

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](../LICENCE.md)).

| Durée | Niveau | Chapitres du cours | Version Python |
| --- | --- | --- | --- |
| 2 h 30 (1 h 45 de commandes + 45 min de code) | Débutant | Chapitre 2 : topics, partitions, offsets, clés · Chapitre 3 : réplication, ISR | Python 3 · confluent-kafka 2.16 |

## Objectifs

À la fin de cet atelier, vous saurez :

1. Créer, lister, décrire, modifier et supprimer un topic.
2. Expliquer ce qu'est une partition, un offset, et pourquoi l'ordre n'est garanti **que dans une partition**.
3. Produire des messages **sans clé** et **avec clé**, et prévoir dans quelle partition ira un message.
4. Mesurer les conséquences de l'**ajout de partitions** sur la répartition des clés.
5. Choisir un **facteur de réplication**, lire les colonnes `Leader`, `Replicas` et `Isr`, et observer ce que devient une partition quand un nœud tombe.
6. Modifier la configuration d'un topic : rétention et compaction.

## Prérequis

- **Atelier 1 terminé** : le cluster de 3 nœuds est installé.
- Démarrez-le depuis le dossier de l'atelier 1 :

  ```bash
  cd ~/kafka-ateliers/KAFKA_PYTHON/atelier-01-installation
  ./scripts/05_demarrer_cluster.sh
  ```

  **Ce que vous devez voir** : 3 nœuds en marche et un `LeaderId` dans l'état du quorum.

- Ouvrez **deux terminaux** : l'un pour produire, l'autre pour consommer.

> Avec l'option Docker de l'atelier 1, remplacez chaque commande `kafka-xxx.sh ... --bootstrap-server localhost:9092` par `docker exec -it kafka-1 /opt/kafka/bin/kafka-xxx.sh ... --bootstrap-server kafka-1:19092`. L'arrêt d'un nœud se fait avec `docker stop kafka-2`.

## Déroulé

| Partie | Contenu | Durée |
| --- | --- | --- |
| Notions | Le vocabulaire de l'atelier | 10 min |
| Partie A | Commandes natives, en 9 étapes | 1 h 35 |
| Partie B | Code Python : administrer les topics, prévoir la partition d'une clé, lire une partition | 45 min |
| Fin | Erreurs fréquentes, résumé, questions, bonus | — |

Pour raccourcir les commandes, définissez une fois par terminal :

```bash
export BS=localhost:9092,localhost:9192,localhost:9292
```

`$BS` (*bootstrap servers*) remplacera la liste des nœuds dans toutes les commandes de l'atelier.

---

## Les notions à connaître

| Notion | Explication |
| --- | --- |
| **Topic** | Un flux de messages portant un nom, par exemple `commandes`. Les messages y sont **ajoutés à la fin**, jamais modifiés. |
| **Partition** | Un morceau du topic. Un topic de 3 partitions est stocké comme 3 journaux indépendants, répartis sur les nœuds. Les partitions permettent de répartir la charge et de lire en parallèle. |
| **Offset** | Le numéro d'ordre d'un message **dans sa partition** : 0, 1, 2… L'offset 5 de la partition 0 et l'offset 5 de la partition 1 sont deux messages différents. |
| **Ordre** | Kafka garantit l'ordre des messages **à l'intérieur d'une partition**, pas entre les partitions d'un même topic. |
| **Clé** (*key*) | Une valeur facultative attachée au message, par exemple un identifiant de client. Elle décide de la partition. |
| **Partitionneur** | Le composant du producer qui choisit la partition. Avec une clé : `hash(clé) modulo nombre de partitions`. Sans clé : il remplit un lot de messages dans une partition, puis passe à une autre (partitionneur *sticky*). |
| **Facteur de réplication** (RF) | Le nombre de copies de chaque partition, chacune sur un nœud différent. RF = 3 : 3 copies. Le RF ne peut pas dépasser le nombre de nœuds. |
| **Leader** | Pour chaque partition, le nœud qui reçoit les écritures et sert les lectures. |
| **Follower** | Un nœud qui détient une copie de la partition et la tient à jour en lisant le leader. |
| **ISR** (*in-sync replicas*) | Les copies à jour, leader compris. Si le leader tombe, le nouveau leader est choisi dans l'ISR. |
| **Leader préféré** | Le premier nœud de la liste `Replicas`. Kafka lui rend la direction de la partition quand il revient, pour équilibrer la charge. |
| **Segment** | Sur le disque, une partition est découpée en fichiers appelés segments. Kafka supprime ou compacte des segments entiers, jamais des messages isolés. |
| **Rétention** | La durée (ou la taille) pendant laquelle Kafka garde les messages : 7 jours par défaut, qu'ils aient été lus ou non. |
| **Compaction** | Une autre politique de conservation : Kafka garde **la dernière valeur de chaque clé** et efface les anciennes. Utile pour un état (par exemple, l'état actuel de chaque station). |
| **Configuration de topic** | Un réglage propre à un topic (`retention.ms`, `cleanup.policy`…), qui remplace la valeur par défaut du cluster. |

**Ce que vous allez construire** :

```
Topic "commandes" : 3 partitions, RF = 3
                    Nœud 1        Nœud 2        Nœud 3
  Partition 0 :   [Leader]      [Follower]    [Follower]
  Partition 1 :   [Follower]    [Leader]      [Follower]
  Partition 2 :   [Follower]    [Follower]    [Leader]

Topic "journal-rf1" : 3 partitions, RF = 1  (une seule copie : fragile)
  Partition 0 :   [Leader]
  Partition 1 :                 [Leader]
  Partition 2 :                               [Leader]
```

La répartition exacte des leaders sur votre cluster peut différer.

---

## Partie A — Commandes natives

### Étape 1 — Créer et lister des topics

On crée deux topics de 3 partitions, l'un avec 3 copies, l'autre avec une seule :

```bash
kafka-topics.sh --bootstrap-server $BS --create --topic commandes \
  --partitions 3 --replication-factor 3

kafka-topics.sh --bootstrap-server $BS --create --topic journal-rf1 \
  --partitions 3 --replication-factor 1
```

| Option | Rôle |
| --- | --- |
| `--create --topic <nom>` | Crée le topic portant ce nom. |
| `--partitions 3` | Nombre de partitions. On pourra l'**augmenter** plus tard, jamais le diminuer. |
| `--replication-factor 3` | Nombre de copies de chaque partition. Sans cette option, la valeur par défaut du cluster s'applique (`default.replication.factor=3`, fixé à l'atelier 1). |

**Ce que vous devez voir** : `Created topic commandes.` puis `Created topic journal-rf1.`

Listez les topics :

```bash
kafka-topics.sh --bootstrap-server $BS --list
```

Vous voyez vos topics, et peut-être `atelier1-test` et `__consumer_offsets`. Les noms qui commencent par `__` sont des **topics internes** de Kafka : ne les modifiez jamais.

**Provoquez deux erreurs volontairement**, pour savoir les reconnaître :

```bash
# 1. Un facteur de réplication supérieur au nombre de nœuds
kafka-topics.sh --bootstrap-server $BS --create --topic trop-de-copies \
  --partitions 1 --replication-factor 4

# 2. Un topic qui existe déjà
kafka-topics.sh --bootstrap-server $BS --create --topic commandes --partitions 3
```

**Ce que vous devez voir** :

1. Une erreur indiquant que le facteur de réplication (4) dépasse le nombre de brokers disponibles (3). Une copie par nœud au maximum : avec 3 nœuds, RF = 3 est le plafond.
2. Une erreur indiquant que le topic `commandes` existe déjà. Dans un script, l'option `--if-not-exists` évite cette erreur.

> **Règles de nommage** : lettres, chiffres, `.`, `_` et `-`, 249 caractères au plus. Évitez de mélanger `.` et `_` dans vos noms : Kafka les traite comme identiques dans les noms de ses métriques et vous avertira d'une collision possible.

### Étape 2 — Décrire un topic

```bash
kafka-topics.sh --bootstrap-server $BS --describe --topic commandes
```

**Exemple de résultat** :

```
Topic: commandes  TopicId: 5XQ...  PartitionCount: 3  ReplicationFactor: 3  Configs: min.insync.replicas=2
    Topic: commandes  Partition: 0  Leader: 1  Replicas: 1,2,3  Isr: 1,2,3
    Topic: commandes  Partition: 1  Leader: 2  Replicas: 2,3,1  Isr: 2,3,1
    Topic: commandes  Partition: 2  Leader: 3  Replicas: 3,1,2  Isr: 3,1,2
```

| Élément | Ce qu'il faut lire |
| --- | --- |
| `PartitionCount` / `ReplicationFactor` | 3 partitions, 3 copies chacune. |
| `Configs` | Les réglages propres au topic, ou hérités du cluster et affichés (ici `min.insync.replicas=2`). |
| `Leader` | Le nœud qui dirige la partition. Les leaders sont répartis : chaque nœud en dirige un. |
| `Replicas` | Les nœuds qui détiennent une copie. Le **premier** de la liste est le leader préféré. |
| `Isr` | Les copies à jour. Quand tout va bien, `Isr` contient les mêmes nœuds que `Replicas`. |

Des colonnes `Elr` et `LastKnownElr` peuvent aussi s'afficher : elles concernent un mécanisme avancé de Kafka 4 et sont ignorées ici.

Décrivez maintenant `journal-rf1` :

```bash
kafka-topics.sh --bootstrap-server $BS --describe --topic journal-rf1
```

**Ce que vous devez observer** : une seule valeur dans `Replicas` et dans `Isr`. Chaque partition n'existe que sur un nœud.

Deux options de diagnostic très utiles, que vous réutiliserez à l'étape 7 :

```bash
kafka-topics.sh --bootstrap-server $BS --describe --under-replicated-partitions
kafka-topics.sh --bootstrap-server $BS --describe --unavailable-partitions
```

- `--under-replicated-partitions` : les partitions dont certaines copies ne sont plus à jour.
- `--unavailable-partitions` : les partitions **sans leader**, donc illisibles et impossibles à écrire.

**Ce que vous devez voir** : rien. Une sortie vide signifie que tout va bien.

### Étape 3 — Les partitions sur le disque et les offsets

Une partition est un dossier sur le disque de chaque nœud qui en a une copie :

```bash
ls ~/kafka-data/node-1/ | grep -E 'commandes|journal'
ls ~/kafka-data/node-1/commandes-0/
```

**Ce que vous devez voir** :

- des dossiers `commandes-0`, `commandes-1`, `commandes-2` (RF = 3 : chaque nœud a les 3), et **un seul** dossier `journal-rf1-N` (RF = 1 : chaque nœud n'en a qu'un) ;
- dans `commandes-0`, des fichiers `00000000000000000000.log`, `.index` et `.timeindex`. Le `.log` est le **segment** qui contient les messages ; son nom est l'offset de son premier message.

Consultez la position de fin de chaque partition :

```bash
kafka-get-offsets.sh --bootstrap-server $BS --topic commandes
```

**Ce que vous devez voir** : `commandes:0:0`, `commandes:1:0`, `commandes:2:0`. Le format est `topic:partition:offset`, et l'offset affiché est le **prochain** offset qui sera attribué. Les partitions sont vides.

### Étape 4 — Produire sans clé

Envoyez 20 messages d'un coup, en passant une liste de nombres au producer console :

```bash
seq 1 20 | kafka-console-producer.sh --bootstrap-server $BS --topic commandes
```

- `seq 1 20` écrit les nombres de 1 à 20, un par ligne.
- Le `|` (*pipe*) envoie cette sortie au producer : chaque ligne devient un message, **sans clé**.

Lisez le topic en affichant la partition et l'offset de chaque message :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes --from-beginning \
  --formatter-property print.partition=true --formatter-property print.offset=true
```

Les propriétés `print.partition` et `print.offset` ajoutent ces informations devant chaque valeur. Laissez le consumer ouvert, ou quittez avec `Ctrl+C`.

> **Noms d'options depuis Kafka 4.2** : `--reader-property` (producer console) et `--formatter-property` (consumer console) remplacent l'ancienne option `--property`, que vous trouverez dans la plupart des tutoriels et des anciens TP. L'ancien nom fonctionne encore en Kafka 4.x avec un avertissement, et disparaîtra en Kafka 5.0.


**Ce que vous devez observer** :

- Les messages sont groupés par partition, pas affichés de 1 à 20 : **l'ordre global n'est pas conservé**.
- Il est probable que la plupart des messages, voire tous, soient dans **une seule partition**. C'est le partitionneur *sticky* : sans clé, le producer remplit un lot dans une partition, l'envoie, puis passe à une autre. Les 20 messages, envoyés d'un coup, tiennent souvent dans un seul lot.

Vérifiez avec les offsets :

```bash
kafka-get-offsets.sh --bootstrap-server $BS --topic commandes
```

Envoyez maintenant des messages à la main, une ligne toutes les quelques secondes :

```bash
kafka-console-producer.sh --bootstrap-server $BS --topic commandes
```

Tapez `a`, `b`, `c`, `d`, `e`, `f` en attendant 2 secondes entre chaque, puis quittez avec `Ctrl+C`. Relisez avec le consumer : envoyés un par un, les messages se répartissent sur plusieurs partitions.

**Lire une seule partition** : l'ordre y est garanti.

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes \
  --partition 0 --offset earliest --formatter-property print.offset=true
```

- `--partition 0` : lire uniquement la partition 0.
- `--offset earliest` : depuis son premier message. On peut aussi donner un numéro, par exemple `--offset 3`.

**Ce que vous devez voir** : des offsets strictement croissants, sans trou.

> **À retenir** : sans clé, les messages sont bien répartis, mais rien ne garantit que deux messages liés arrivent dans la même partition, ni qu'ils soient relus dans l'ordre d'envoi.

### Étape 5 — Produire avec une clé

Pour qu'une commande et ses mises à jour soient lues dans l'ordre, il faut qu'elles arrivent dans la **même partition**. C'est le rôle de la clé.

Créez un fichier de messages au format `clé:valeur` :

```bash
cat > ~/messages-cles.txt <<'EOF'
client-1:commande 101 créée
client-2:commande 201 créée
client-3:commande 301 créée
client-4:commande 401 créée
client-5:commande 501 créée
client-1:commande 101 payée
client-2:commande 201 payée
client-3:commande 301 payée
client-1:commande 101 expédiée
client-3:commande 301 expédiée
EOF
```

`cat > fichier <<'EOF' ... EOF` écrit les lignes qui suivent dans le fichier, jusqu'au mot `EOF`. Le même fichier est fourni dans le dossier [`donnees/`](donnees/) de l'atelier.

Envoyez-le en demandant au producer de lire la clé :

```bash
kafka-console-producer.sh --bootstrap-server $BS --topic commandes \
  --reader-property parse.key=true --reader-property key.separator=: < ~/messages-cles.txt
```

| Option | Rôle |
| --- | --- |
| `--reader-property parse.key=true` | Chaque ligne contient une clé et une valeur. `--reader-property` passe un réglage au **lecteur** de lignes du producer console. |
| `--reader-property key.separator=:` | Le caractère qui sépare la clé de la valeur. |
| `< fichier` | Le contenu du fichier est envoyé au producer, comme si vous le tapiez. |

Relisez en affichant aussi la clé :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes --from-beginning \
  --formatter-property print.key=true --formatter-property print.partition=true --formatter-property key.separator=" | "
```

Le consumer affiche aussi les messages sans clé de l'étape 4 : leur clé apparaît comme `null`.

**Ce que vous devez observer** : tous les messages d'un même client sont dans la **même partition**, et dans l'ordre (créée, payée, expédiée). Avec 3 partitions, vous devez obtenir exactement :

| Clé | Partition |
| --- | --- |
| `client-1` | 0 |
| `client-2` | 1 |
| `client-3` | 2 |
| `client-4` | 0 |
| `client-5` | 1 |

Comment pouvons-nous le prévoir ? Le partitionneur calcule une empreinte de la clé avec l'algorithme **murmur2**, puis prend le reste de la division par le nombre de partitions :

```
partition = murmur2(clé) modulo nombre_de_partitions
```

Le calcul ne dépend que de la clé et du nombre de partitions : la même clé tombe donc toujours dans la même partition, quel que soit le moment ou le producer. La partie B fait ce calcul dans le code.

Remarquez aussi que `client-1` et `client-4` partagent la partition 0 : une partition contient plusieurs clés. La clé garantit le regroupement d'une clé, pas une partition par clé.

> **À retenir** : choisissez comme clé l'identifiant dont les messages doivent rester ordonnés : un client, une commande, une station de vélos. Une clé trop peu variée (par exemple un pays, quand 90 % des commandes viennent de France) concentre la charge sur une partition : on parle de **clé chaude**.

### Étape 6 — Ajouter des partitions

Le trafic augmente : on passe `commandes` à 6 partitions.

```bash
kafka-topics.sh --bootstrap-server $BS --alter --topic commandes --partitions 6
kafka-topics.sh --bootstrap-server $BS --describe --topic commandes
```

**Ce que vous devez voir** : 6 partitions. Les nouvelles partitions (3, 4, 5) sont vides ; les anciens messages ne bougent pas.

Renvoyez le même fichier, puis relisez :

```bash
kafka-console-producer.sh --bootstrap-server $BS --topic commandes \
  --reader-property parse.key=true --reader-property key.separator=: < ~/messages-cles.txt

kafka-console-consumer.sh --bootstrap-server $BS --topic commandes --from-beginning \
  --formatter-property print.key=true --formatter-property print.partition=true --formatter-property key.separator=" | "
```

**Ce que vous devez observer** :

| Clé | Partition avec 3 partitions | Partition avec 6 partitions |
| --- | --- | --- |
| `client-1` | 0 | 0 |
| `client-2` | 1 | 1 |
| `client-3` | 2 | **5** |
| `client-4` | 0 | **3** |
| `client-5` | 1 | **4** |

Le modulo a changé : `client-3`, `client-4` et `client-5` écrivent désormais dans une autre partition. Les messages de `client-3` sont maintenant **répartis sur deux partitions** (2 pour les anciens, 5 pour les nouveaux) : un consumer peut lire un « expédiée » récent avant un « créée » ancien. L'ordre par clé est cassé pour ces clés.

Essayez de revenir à 3 partitions :

```bash
kafka-topics.sh --bootstrap-server $BS --alter --topic commandes --partitions 3
```

**Ce que vous devez voir** : une erreur. Kafka ne sait pas réduire le nombre de partitions, car il faudrait déplacer des messages et renuméroter leurs offsets. La seule solution est de recréer le topic.

> **À retenir** : fixez le nombre de partitions dès la création, en prévoyant la croissance. Si des clés sont utilisées, l'ajout de partitions déplace une partie d'entre elles. Le chapitre 9 du cours donne une méthode de dimensionnement.

### Étape 7 — La réplication à l'épreuve d'une panne

On va comparer le comportement de `commandes` (RF = 3) et de `journal-rf1` (RF = 1) quand un nœud tombe.

Écrivez d'abord quelques messages dans `journal-rf1`, avec des clés qui couvrent les 3 partitions :

```bash
kafka-console-producer.sh --bootstrap-server $BS --topic journal-rf1 \
  --reader-property parse.key=true --reader-property key.separator=: < ~/messages-cles.txt
kafka-get-offsets.sh --bootstrap-server $BS --topic journal-rf1
kafka-topics.sh --bootstrap-server $BS --describe --topic journal-rf1
```

Notez quelle partition de `journal-rf1` a pour leader le nœud 2.

**Arrêtez le nœud 2** (avec le script de l'atelier 1, qui cible son PID) :

```bash
~/kafka-ateliers/KAFKA_PYTHON/atelier-01-installation/scripts/07_arreter_noeud.sh 2
```

Observez les deux topics :

```bash
kafka-topics.sh --bootstrap-server $BS --describe --topic commandes
kafka-topics.sh --bootstrap-server $BS --describe --topic journal-rf1
kafka-topics.sh --bootstrap-server $BS --describe --under-replicated-partitions
kafka-topics.sh --bootstrap-server $BS --describe --unavailable-partitions
```

**Ce que vous devez observer** :

| Topic | Effet de la panne du nœud 2 |
| --- | --- |
| `commandes` (RF = 3) | Le nœud 2 disparaît des `Isr`. Les partitions qu'il dirigeait ont un **nouveau leader**, choisi dans l'ISR. Ses partitions apparaissent dans `--under-replicated-partitions` : moins de copies à jour, mais **aucune donnée inaccessible**. |
| `journal-rf1` (RF = 1) | La partition hébergée par le nœud 2 n'a plus de leader (`Leader: none`). Elle apparaît dans `--unavailable-partitions` : ses messages sont **inaccessibles** jusqu'au retour du nœud. |

Vérifiez-le en lisant les deux topics :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes --from-beginning --timeout-ms 10000
kafka-console-consumer.sh --bootstrap-server $BS --topic journal-rf1 --from-beginning --timeout-ms 10000
```

`--timeout-ms 10000` arrête le consumer après 10 secondes sans nouveau message.

**Ce que vous devez voir** : tous les messages de `commandes`, mais une partie seulement de ceux de `journal-rf1`. Il manque ceux de la partition du nœud 2.

**Redémarrez le nœud 2** :

```bash
~/kafka-ateliers/KAFKA_PYTHON/atelier-01-installation/scripts/05_demarrer_cluster.sh 2
kafka-topics.sh --bootstrap-server $BS --describe --topic commandes
```

**Ce que vous devez observer** : le nœud 2 revient dans les `Isr` après avoir rattrapé les messages manqués, et la partition de `journal-rf1` redevient disponible. En revanche, le nœud 2 n'est peut-être plus **leader** de ses partitions préférées : la charge est déséquilibrée.

Kafka rééquilibre automatiquement au bout de quelques minutes. Pour le faire tout de suite, déclenchez une **élection du leader préféré** :

```bash
kafka-leader-election.sh --bootstrap-server $BS --election-type PREFERRED --all-topic-partitions
kafka-topics.sh --bootstrap-server $BS --describe --topic commandes
```

**Ce que vous devez voir** : chaque partition a de nouveau pour leader le **premier** nœud de sa liste `Replicas`.

> **À retenir** : RF = 1 ne protège de rien ; RF = 3 est la norme en production. Le facteur de réplication d'un topic existant ne se change pas avec `kafka-topics.sh --alter` : il faut une **réaffectation** de partitions (`kafka-reassign-partitions.sh`, chapitre 9). Choisissez-le à la création.

### Étape 8 — Configurer un topic : rétention et compaction

#### 8.1 Lire et modifier la configuration

```bash
# Les réglages propres au topic
kafka-configs.sh --bootstrap-server $BS --describe --entity-type topics --entity-name commandes

# Tous les réglages, y compris les valeurs par défaut héritées
kafka-configs.sh --bootstrap-server $BS --describe --all --entity-type topics --entity-name commandes | grep -E 'retention|cleanup|segment'
```

- `kafka-configs.sh` lit et modifie la configuration des topics, des brokers, des utilisateurs…
- `--entity-type topics --entity-name commandes` : la cible est le topic `commandes`.
- `--all` affiche aussi les valeurs par défaut, avec leur origine (`DEFAULT_CONFIG`, `STATIC_BROKER_CONFIG`…).

**Ce que vous devez voir** : `retention.ms=604800000` (7 jours en millisecondes) et `cleanup.policy=delete`.

Réduisez la rétention de `commandes` à 1 heure, puis revenez à la valeur par défaut :

```bash
kafka-configs.sh --bootstrap-server $BS --alter --entity-type topics --entity-name commandes \
  --add-config retention.ms=3600000
kafka-configs.sh --bootstrap-server $BS --describe --entity-type topics --entity-name commandes

kafka-configs.sh --bootstrap-server $BS --alter --entity-type topics --entity-name commandes \
  --delete-config retention.ms
```

- `--add-config clé=valeur` : ajoute ou modifie un réglage. Il s'applique **sans redémarrage**.
- `--delete-config clé` : supprime le réglage propre au topic, qui reprend la valeur par défaut du cluster.

> La rétention s'applique par **segment** entier : un message plus ancien que `retention.ms` n'est effacé que lorsque tout son segment l'est. Le segment en cours d'écriture (*actif*) n'est jamais supprimé. C'est pourquoi le TP Vélib réduit aussi `segment.ms`.

#### 8.2 La compaction : garder la dernière valeur de chaque clé

Imaginons un topic qui contient l'état de chaque station de vélos. Seule la dernière valeur de chaque station nous intéresse : la compaction efface les anciennes.

```bash
kafka-topics.sh --bootstrap-server $BS --create --topic etat-stations \
  --partitions 1 --replication-factor 3 \
  --config cleanup.policy=compact \
  --config segment.ms=60000 \
  --config min.cleanable.dirty.ratio=0.01 \
  --config delete.retention.ms=60000
```

| Réglage | Rôle |
| --- | --- |
| `cleanup.policy=compact` | Conserver la dernière valeur de chaque clé, au lieu de supprimer par ancienneté. |
| `segment.ms=60000` | Fermer le segment actif toutes les minutes, pour qu'il devienne compactable. Ne descendez pas en dessous d'une minute : c'est le minimum annoncé pour Kafka 5.0. |
| `min.cleanable.dirty.ratio=0.01` | Compacter dès que 1 % du journal est obsolète (50 % par défaut). Réglage de TP uniquement. |
| `delete.retention.ms=60000` | Durée de vie des messages de suppression (voir plus bas). |

`--partitions 1` permet de tout relire dans l'ordre en une seule partition.

Envoyez plusieurs états successifs pour 3 stations :

```bash
kafka-console-producer.sh --bootstrap-server $BS --topic etat-stations \
  --reader-property parse.key=true --reader-property key.separator=:
```

Tapez :

```
station-1:vélos=10
station-2:vélos=5
station-3:vélos=8
station-1:vélos=9
station-1:vélos=7
station-2:vélos=4
station-3:vélos=12
```

**Attendez un peu plus d'une minute**, puis tapez un dernier message, `station-3:vélos=11`, et quittez avec `Ctrl+C`. Ce dernier message arrive après l'échéance de `segment.ms` : il provoque la fermeture du segment précédent, qui devient compactable.

Patientez encore 30 secondes environ, le temps que le compacteur passe, puis relisez :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic etat-stations --from-beginning \
  --formatter-property print.key=true --formatter-property print.offset=true --timeout-ms 10000
```

**Ce que vous devez observer** : il ne reste qu'une valeur par station dans l'ancien segment (`station-1:vélos=7`, `station-2:vélos=4`, `station-3:vélos=12`), plus le dernier message (`station-3:vélos=11`), encore dans le segment actif. Les **offsets ont des trous** : la compaction supprime des messages mais ne renumérote jamais les offsets.

Si tous les messages sont encore là, la compaction n'est pas encore passée : attendez une minute et relisez. Elle se déclenche en tâche de fond et n'est jamais instantanée.

**Supprimer une clé** : on envoie un message avec cette clé et une valeur **nulle**, appelé *tombstone* (« pierre tombale »). Le producer console le permet avec l'option `null.marker` (depuis Kafka 3.2) : le texte choisi comme marqueur est envoyé comme une valeur nulle.

```bash
kafka-console-producer.sh --bootstrap-server $BS --topic etat-stations \
  --reader-property parse.key=true --reader-property key.separator=: \
  --reader-property null.marker=NULL
```

Tapez `station-2:NULL`, puis quittez avec `Ctrl+C`. Relisez le topic (commande ci-dessus) : la dernière ligne est `station-2	null`.

**Ce que vous devez observer** après la compaction suivante (attendez plus d'une minute, envoyez un autre message pour fermer le segment, puis patientez 30 secondes) : toutes les anciennes valeurs de `station-2` ont disparu, et il ne reste que le tombstone. Celui-ci est conservé pendant `delete.retention.ms` (ici 60 secondes), le temps que les consumers voient la suppression, puis il est effacé à son tour lors d'une compaction ultérieure.

> Le marqueur doit valoir **exactement** `NULL` : `NULL et autre chose` est envoyé comme un texte ordinaire. Choisissez un marqueur qui ne peut pas apparaître dans vos données. La partie B montre la même chose dans le code (`producteur_cles.py` envoie un tombstone pour `station-2`).

> **À retenir** : `delete` convient aux événements (commandes passées, journaux) ; `compact` convient à un état ou à une table de référence (dernière position d'un camion, état d'une station, profil d'un client).

### Étape 9 — Supprimer des topics

```bash
kafka-topics.sh --bootstrap-server $BS --delete --topic journal-rf1
kafka-topics.sh --bootstrap-server $BS --list
```

**Ce que vous devez voir** : `journal-rf1` a disparu de la liste. Sur le disque, son dossier est d'abord renommé avec le suffixe `-delete`, puis effacé quelques instants plus tard.

Gardez `commandes` et `etat-stations` : ils serviront dans la partie B et dans les ateliers suivants.

> **Attention** : la suppression est définitive et immédiate, sans corbeille. En production, la création et la suppression de topics sont souvent réservées aux administrateurs, avec `auto.create.topics.enable=false` pour éviter qu'une faute de frappe crée un topic.

### Récapitulatif des commandes natives

| Besoin | Commande |
| --- | --- |
| Créer un topic | `kafka-topics.sh --create --topic <nom> --partitions <n> --replication-factor <rf>` |
| Lister / décrire | `kafka-topics.sh --list` / `--describe --topic <nom>` |
| Partitions en difficulté | `kafka-topics.sh --describe --under-replicated-partitions` / `--unavailable-partitions` |
| Augmenter les partitions | `kafka-topics.sh --alter --topic <nom> --partitions <n>` |
| Supprimer un topic | `kafka-topics.sh --delete --topic <nom>` |
| Offsets de fin | `kafka-get-offsets.sh --topic <nom>` |
| Produire avec clé | `kafka-console-producer.sh --reader-property parse.key=true --reader-property key.separator=:` |
| Afficher clé, partition, offset | `kafka-console-consumer.sh --formatter-property print.key=true --formatter-property print.partition=true --formatter-property print.offset=true` |
| Lire une partition | `kafka-console-consumer.sh --partition <n> --offset earliest` |
| Élection du leader préféré | `kafka-leader-election.sh --election-type PREFERRED --all-topic-partitions` |
| Lire / modifier la configuration | `kafka-configs.sh --describe` / `--alter --add-config` / `--delete-config` |

Toutes ces commandes prennent l'option `--bootstrap-server $BS`.

---

## Partie B — Code Python

Vous allez retrouver dans le code les trois idées de la partie A : administrer un topic, prévoir la partition d'une clé, lire une partition dans l'ordre. Le cluster doit être démarré, et les topics `commandes` et `etat-stations` doivent exister (étapes 5 et 8).

### B.1 Les fichiers de l'atelier

```bash
cd ~/kafka-ateliers/KAFKA_PYTHON
source .venv/bin/activate          # l'environnement créé à l'atelier 1
cd atelier-02-topics
```

| Fichier | Rôle |
| --- | --- |
| `gestion_topics.py` | Créer, décrire, configurer et agrandir un topic (AdminClient). |
| `partitionneur.py` | Le calcul de la partition d'une clé : l'algorithme murmur2 de Kafka, réécrit en Python. |
| `producteur_cles.py` | Calculer la partition attendue de chaque clé, envoyer, comparer ; envoyer un tombstone. |
| `lecture_partition.py` | Lire une partition précise du début à la fin. |

### B.2 Administrer un topic : `gestion_topics.py`

Le programme crée le topic `atelier2-code`, le décrit, change sa rétention, le passe à 4 partitions, puis liste les topics. C'est l'équivalent des étapes 1, 2, 6 et 8.1.

```python
# Créer : nom, partitions, facteur de réplication, réglages du topic
nouveau = NewTopic("atelier2-code", num_partitions=3, replication_factor=3,
                   config={"retention.ms": "86400000"})
futures = admin.create_topics([nouveau])           # {nom du topic: future}

# Décrire : chaque partition a un leader, des réplicas et un ISR
description = admin.describe_topics(TopicCollection(["atelier2-code"]))["atelier2-code"].result()
for p in description.partitions:
    p.id, p.leader, p.replicas, p.isr

# Modifier un réglage (équivalent de kafka-configs.sh --add-config)
ConfigEntry("retention.ms", "3600000", incremental_operation=AlterConfigOpType.SET)

# Augmenter le nombre de partitions
admin.create_partitions([NewPartitions("atelier2-code", 4)])
```

| Notion | Explication |
| --- | --- |
| Dictionnaire de *futures* | Les méthodes de l'AdminClient traitent plusieurs objets à la fois et renvoient un dictionnaire `{objet: future}`. On appelle `.result()` sur chaque future pour attendre la réponse et déclencher l'éventuelle erreur. |
| `KafkaException` / `KafkaError` | L'exception levée en cas d'erreur du cluster ; `e.args[0].code()` donne le code d'erreur. Le programme reconnaît ainsi `TOPIC_ALREADY_EXISTS` et continue, ce qui permet de le relancer. |
| `ConfigResource` | La cible d'une modification de configuration : un topic, un broker… |
| `AlterConfigOpType.SET` | Fixer une valeur. `DELETE` revient à la valeur par défaut, comme `--delete-config`. |

Lancez-le, deux fois de suite :

```bash
python gestion_topics.py
```

**Ce que vous devez voir** : à la première exécution, `Topic créé`, une description à 3 partitions, `retention.ms vaut maintenant : 3600000`, puis une description à 4 partitions. À la seconde, `existe déjà : on continue`, et le topic garde ses 4 partitions.

Vérifiez avec la ligne de commande que le code a bien agi :

```bash
kafka-topics.sh --bootstrap-server $BS --describe --topic atelier2-code
```

### B.3 Prévoir la partition d'une clé : `producteur_cles.py`

Le programme envoie 3 messages pour chacune des clés `client-1` à `client-5` dans `commandes`. Il compare la partition **calculée** par le programme avec la partition **choisie** par le producer.

**Un point important, propre à Python.** La bibliothèque `confluent-kafka` repose sur `librdkafka`, dont le partitionneur par défaut n'est **pas** celui de Java : une même clé peut atterrir dans des partitions différentes selon qu'elle est envoyée par un programme Java ou Python. Dans un système où les deux langages écrivent dans le même topic, l'ordre par clé serait cassé. On aligne donc Python sur Java :

```python
producer = Producer({
    "bootstrap.servers": BOOTSTRAP,
    "partitioner": "murmur2_random",   # le même calcul que Java et la console
})
```

`murmur2_random` utilise murmur2 pour les messages avec clé, comme Java, et répartit au hasard les messages sans clé.

Le calcul de la partition attendue se trouve dans `partitionneur.py` :

```python
def partition_attendue(cle, nb_partitions):
    empreinte = murmur2(cle.encode("utf-8"))
    return (empreinte & 0x7FFFFFFF) % nb_partitions      # rendre positif, puis modulo
```

| Notion | Explication |
| --- | --- |
| `murmur2` | La fonction d'empreinte du partitionneur Java, réécrite à l'identique : elle transforme les octets de la clé en un nombre entier. `& 0x7FFFFFFF` rend ce nombre positif, puis on prend le reste de la division (`%`) par le nombre de partitions. |
| `list_topics(topic)` | Les métadonnées du topic, dont la liste de ses partitions. |
| *Callback* | `on_delivery=accuse_reception` : la fonction appelée à la réponse du broker. Ici, elle note la partition obtenue. |
| Tombstone | `produce("etat-stations", key=b"station-2", value=None)` : une valeur `None` demande la suppression de la clé à la prochaine compaction. |

```bash
python producteur_cles.py
```

**Exemple de résultat** (avec 6 partitions, après l'étape 6) :

```
Le topic commandes a 6 partition(s).

Clé        Partition calculée   Partition(s) observée(s)
client-1   0                    [0]
client-2   1                    [1]
client-3   5                    [5]
client-4   3                    [3]
client-5   4                    [4]

Tombstone envoyé pour station-2 dans etat-stations.
```

**Ce que vous devez vérifier** : pour chaque clé, une seule partition observée, égale à la partition calculée, et égale à celle de la console à l'étape 6.

**Faites l'expérience** : supprimez la ligne `"partitioner": "murmur2_random"` et relancez. Les partitions observées ne correspondent plus au calcul ni à la console, mais chaque clé reste dans une seule partition. Remettez la ligne ensuite.

Après la prochaine compaction d'`etat-stations` (une à deux minutes, et il faut un nouveau message pour fermer le segment), `station-2` disparaît du topic. Relisez-le avec la commande de l'étape 8.2 pour le vérifier.

### B.4 Lire une partition : `lecture_partition.py`

```python
debut, fin = consumer.get_watermark_offsets(TopicPartition(topic, numero), timeout=10)
consumer.assign([TopicPartition(topic, numero, OFFSET_BEGINNING)])
```

| Notion | Explication |
| --- | --- |
| `get_watermark_offsets` | Les offsets de début et de fin de la partition. La fin est le prochain offset qui sera écrit, comme `kafka-get-offsets.sh`. On lit jusqu'à l'atteindre. |
| `assign` | Le programme choisit lui-même ses partitions. L'autre mode, `subscribe`, laisse un groupe répartir les partitions entre plusieurs consumers (atelier 4). La bibliothèque exige un `group.id`, mais aucune position n'est enregistrée (`enable.auto.commit: False`). |
| `OFFSET_BEGINNING` | Commencer au premier message encore présent. On peut aussi donner un numéro d'offset précis. |

```bash
python lecture_partition.py commandes 5
```

**Ce que vous devez voir** : les messages de `client-3` envoyés après le passage à 6 partitions, avec des offsets croissants. Relancez avec `commandes 2` : vous y trouvez les **anciens** messages de `client-3`. C'est la preuve, dans le code, que l'ajout de partitions a coupé l'historique de cette clé en deux.

### B.5 Exercices

1. Dans `producteur_cles.py`, remplacez les clés `client-N` par des noms de villes (`paris`, `lyon`, `toulouse`…). Avant de lancer le programme, prévoyez leurs partitions dans l'interpréteur Python : `from partitionneur import partition_attendue`, puis `partition_attendue("lyon", 6)`.
2. Modifiez `producteur_cles.py` pour envoyer les messages **sans clé** (retirez `key=...`). Combien de partitions sont utilisées ? Comparez avec l'étape 4.
3. Dans `gestion_topics.py`, ajoutez la création d'un topic compacté `profils-clients` (`config={"cleanup.policy": "compact"}`), puis vérifiez sa configuration avec `kafka-configs.sh --describe`.
4. Lancez `lecture_partition.py etat-stations 0` avant puis après la compaction. Notez les trous dans les offsets.

---

## Erreurs fréquentes

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| Erreur à la création : le facteur de réplication dépasse le nombre de brokers | RF supérieur au nombre de nœuds **démarrés**. | Démarrez les 3 nœuds, ou baissez le RF. |
| Erreur à la création : le topic existe déjà | Le topic a déjà été créé. | `--if-not-exists` dans un script, ou choisissez un autre nom. |
| Erreur avec `--alter --partitions` | Vous demandez moins de partitions qu'aujourd'hui. | Impossible : recréez le topic. |
| Tous les messages sans clé arrivent dans la même partition | Partitionneur *sticky* : un lot entier va dans une partition. | Comportement normal. Avec une clé, la répartition dépend de la clé. |
| Les messages d'une même clé sont dans deux partitions | Des partitions ont été ajoutées entre deux envois. | Comportement normal après un ajout : prévoyez le nombre de partitions dès la création. |
| La clé s'affiche `null` dans le consumer | Le producer n'a pas lu la clé. | Ajoutez `--reader-property parse.key=true --reader-property key.separator=:` au producer. |
| Le producer console s'arrête sur une ligne sans séparateur | Avec `parse.key=true`, chaque ligne doit contenir le séparateur. | Vérifiez le format `clé:valeur` de chaque ligne. |
| `Leader: none` sur une partition | Le seul nœud qui en avait une copie (RF = 1) est arrêté. | Redémarrez le nœud ; à l'avenir, utilisez RF = 3. |
| La compaction ne semble rien faire | Le segment actif n'est jamais compacté, et le compacteur passe en tâche de fond. | Attendez plus de `segment.ms`, envoyez un nouveau message pour fermer le segment, attendez encore 30 à 60 secondes. |
| Python et Java n'envoient pas une même clé dans la même partition | Partitionneurs par défaut différents. | En Python : `"partitioner": "murmur2_random"`. |

---

## Résumé

- Un **topic** est découpé en **partitions** ; chaque message y reçoit un **offset**. L'ordre n'est garanti **que dans une partition**.
- **Sans clé**, le partitionneur *sticky* remplit un lot par partition : bonne répartition, aucun ordre entre messages liés.
- **Avec une clé**, `partition = murmur2(clé) modulo nombre de partitions` : une même clé va toujours dans la même partition, tant que le nombre de partitions ne change pas.
- On peut **augmenter** le nombre de partitions, jamais le diminuer ; l'augmenter déplace une partie des clés.
- Le **facteur de réplication** fixe le nombre de copies. Avec RF = 3, une panne ne rend aucune donnée inaccessible ; avec RF = 1, la partition du nœud arrêté devient indisponible.
- L'**ISR** liste les copies à jour ; le leader est choisi dans l'ISR. Après une panne, l'élection du **leader préféré** rééquilibre la charge.
- Un topic se configure à chaud avec `kafka-configs.sh` : `retention.ms` pour la durée de conservation, `cleanup.policy=compact` pour ne garder que la dernière valeur de chaque clé.

## Questions de vérification

1. Le message A est à l'offset 3 de la partition 0, le message B à l'offset 1 de la partition 2. Lequel a été écrit en premier ?
2. Un topic de 4 partitions reçoit les clés `c1`, `c2` et `c3`, chacune 1 000 fois. Combien de partitions au maximum contiennent des messages ? Peut-il y en avoir moins ?
3. Pourquoi l'ajout de partitions casse-t-il l'ordre par clé ?
4. Un topic a RF = 2 sur un cluster de 3 nœuds. Un nœud tombe : des données deviennent-elles inaccessibles ? Et si deux nœuds tombent ?
5. Quelle politique de nettoyage choisir pour le topic `velib-stations` du projet, qui reçoit l'état de chaque station toutes les minutes, si l'on ne s'intéresse qu'à l'état actuel ?

<details>
<summary>Réponses</summary>

1. On ne peut pas le savoir : les offsets ne sont comparables qu'à l'intérieur d'une même partition. Seuls les horodatages des messages donneraient une indication.
2. Trois au maximum, une par clé. Il peut y en avoir moins : deux clés peuvent avoir le même reste modulo 4 et partager une partition.
3. Le calcul `murmur2(clé) modulo N` change quand N change : les nouveaux messages d'une clé vont dans une autre partition que ses anciens messages, et deux partitions ne sont pas lues dans un ordre garanti.
4. Avec un nœud en panne, chaque partition a encore au moins une copie : rien n'est inaccessible. Avec deux nœuds en panne, les partitions dont les 2 copies étaient sur ces nœuds deviennent indisponibles.
5. `cleanup.policy=compact`, avec le numéro de station comme clé : le topic garde la dernière valeur de chaque station.

</details>

## Bonus

### Bonus 1 — Choisir soi-même l'emplacement des copies

Au lieu de laisser Kafka répartir les copies, on peut les placer à la main avec `--replica-assignment` :

```bash
kafka-topics.sh --bootstrap-server $BS --create --topic placement-manuel \
  --replica-assignment 1:2,2:3,3:1
kafka-topics.sh --bootstrap-server $BS --describe --topic placement-manuel
```

`1:2,2:3,3:1` décrit 3 partitions séparées par des virgules. Pour chacune, la liste des nœuds porteurs, séparés par `:`, le premier étant le leader préféré. Le topic a donc 3 partitions et RF = 2.

### Bonus 2 — Passer un topic de RF = 1 à RF = 3

Le facteur de réplication se change par une **réaffectation**. Recréez `journal-rf1`, puis décrivez dans un fichier les nouvelles copies de chaque partition :

```bash
kafka-topics.sh --bootstrap-server $BS --create --topic journal-rf1 --partitions 3 --replication-factor 1

cat > ~/reaffectation.json <<'EOF'
{"version": 1, "partitions": [
  {"topic": "journal-rf1", "partition": 0, "replicas": [1, 2, 3]},
  {"topic": "journal-rf1", "partition": 1, "replicas": [2, 3, 1]},
  {"topic": "journal-rf1", "partition": 2, "replicas": [3, 1, 2]}
]}
EOF

kafka-reassign-partitions.sh --bootstrap-server $BS --reassignment-json-file ~/reaffectation.json --execute
kafka-reassign-partitions.sh --bootstrap-server $BS --reassignment-json-file ~/reaffectation.json --verify
kafka-topics.sh --bootstrap-server $BS --describe --topic journal-rf1
```

**Ce que vous devez voir** : `--verify` annonce que la réaffectation de chaque partition est terminée, et `--describe` affiche `ReplicationFactor: 3`. Le chapitre 9 du cours détaille cette opération, notamment la limitation du débit (`--throttle`) en production.

### Bonus 3 — Préparer le projet Vélib

Le projet final collecte l'état des stations de vélos JCDecaux. Avec ce que vous savez maintenant, répondez sur papier :

- Quelle **clé** donner aux messages, pour que tous les états d'une station soient lus dans l'ordre ?
- **Combien de partitions** créer pour `velib-stations`, sachant que l'on veut pouvoir lancer jusqu'à 6 consumers en parallèle ?
- Quel **facteur de réplication** choisir, et pourquoi ?

---

*Atelier suivant : **Atelier 3 — Producers et acks**.*

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur.*
