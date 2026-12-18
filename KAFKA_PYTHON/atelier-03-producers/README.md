# Atelier 3 — Producers et acks

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](../LICENCE.md)).

| Durée | Niveau | Chapitres du cours | Version Python |
| --- | --- | --- | --- |
| 2 h 30 (1 h 30 de commandes + 1 h de code) | Débutant à intermédiaire | Chapitre 2 : producers, acks, batching · Chapitre 3 : ISR, min.insync.replicas · Chapitre 4 : idempotence | Python 3 · confluent-kafka 2.16 |

## Objectifs

À la fin de cet atelier, vous saurez :

1. Décrire le chemin d'un message dans un producer : sérialisation, partitionneur, lot, envoi, accusé de réception.
2. Choisir le niveau d'accusé de réception (`acks=0`, `1` ou `all`) selon le besoin, et mesurer son coût.
3. Expliquer le rôle de `min.insync.replicas` et reconnaître l'erreur `NotEnoughReplicas`.
4. Expliquer comment l'**idempotence** évite les doublons, et le vérifier dans les fichiers du broker.
5. Régler le regroupement en lots (`linger.ms`, `batch.size`) et la compression pour augmenter le débit.
6. Écrire un producer Python fiable : callback, gestion des erreurs, arrêt propre.

## Prérequis

- **Ateliers 1 et 2 terminés.** Le cluster de 3 nœuds est démarré :

  ```bash
  cd ~/kafka-ateliers/KAFKA_PYTHON/atelier-01-installation
  ./scripts/05_demarrer_cluster.sh
  ```

- Dans chaque terminal, définissez la liste des nœuds et placez-vous dans le dossier de l'atelier :

  ```bash
  export BS=localhost:9092,localhost:9192,localhost:9292
  cd ~/kafka-ateliers/KAFKA_PYTHON/atelier-03-producers
  ```

  Le dossier [`config/`](config/) contient les fichiers de réglages utilisés par les tests de performance.

> Avec l'option Docker de l'atelier 1, lancez les commandes avec `docker exec -it kafka-1 /opt/kafka/bin/...` et `--bootstrap-server kafka-1:19092`, copiez les fichiers de `config/` dans le conteneur (`docker cp config kafka-1:/tmp/config`), et arrêtez un nœud avec `docker stop kafka-3`.

## Déroulé

| Partie | Contenu | Durée |
| --- | --- | --- |
| Notions | Le chemin d'un message, les réglages du producer | 15 min |
| Partie A | Commandes natives, en 7 étapes | 1 h 15 |
| Partie B | Code Python : voir chaque ack, un producer fiable, mesurer les lots | 1 h |
| Fin | Erreurs fréquentes, résumé, questions, bonus | — |

---

## Les notions à connaître

### Le chemin d'un message

Quand votre programme appelle `send()` (Java) ou `produce()` (Python), le message ne part pas tout de suite :

```
 Votre code                          Producer (dans votre programme)                         Cluster
 ─────────                ───────────────────────────────────────────────────           ─────────────
 send(message) ──► 1. Sérialiser ──► 2. Choisir ──► 3. Ranger dans ──► 4. Envoyer ──────► Broker leader
                     clé, valeur      la partition    le lot de cette     le lot          de la partition
                     en octets        (atelier 2)     partition           (fil d'envoi)        │
                                                      attendre linger.ms                       │ 5. Écrire,
                                                      ou batch.size plein                      │    répliquer
 callback  ◄────────────────────────────────── 6. Accusé de réception (ack) ◄──────────────────┘
 (succès ou erreur)
```

| Notion | Explication |
| --- | --- |
| **Sérialisation** | La transformation de la clé et de la valeur en octets, seul format que Kafka transporte. |
| **Lot** (*batch*) | Un groupe de messages destinés à **la même partition**, envoyés en une seule requête. Envoyer 100 messages en un lot coûte bien moins cher que 100 requêtes. |
| **`linger.ms`** | Le temps maximal pendant lequel le producer attend d'autres messages pour remplir un lot. 5 ms par défaut depuis Kafka 4.0 (0 avant). |
| **`batch.size`** | La taille maximale d'un lot, en octets (16 Ko par défaut). Un lot part dès qu'il est plein, sans attendre `linger.ms`. |
| **Compression** (`compression.type`) | Le lot entier est compressé (`gzip`, `snappy`, `lz4`, `zstd`) : moins de réseau et de disque, un peu plus de calcul. Plus les lots sont gros, mieux la compression fonctionne. |
| **Accusé de réception** (*ack*) | La réponse du broker qui confirme l'écriture. |
| **`acks`** | Le niveau d'accusé de réception demandé (détail ci-dessous). |
| **ISR** | Les copies à jour d'une partition, leader compris (atelier 2). |
| **`min.insync.replicas`** | Avec `acks=all`, le nombre minimal de copies à jour pour qu'une écriture soit acceptée. Réglage du topic ou du cluster (2 dans notre cluster). |
| **`NotEnoughReplicas`** | L'erreur renvoyée quand l'ISR compte moins de `min.insync.replicas` copies : le broker refuse l'écriture plutôt que de risquer une perte. |
| **Nouvel essai** (*retry*) | Après une erreur passagère (leader en cours de changement, délai réseau…), le producer renvoie le lot automatiquement. |
| **`delivery.timeout.ms`** | Le délai total accordé à un message, nouveaux essais compris (2 minutes par défaut en Java). Au-delà, le callback reçoit une erreur. |
| **`request.timeout.ms`** | Le temps d'attente de la réponse à **une** requête (30 s par défaut). |
| **Idempotence** | La garantie qu'un message renvoyé après un nouvel essai n'est **écrit qu'une fois**. |
| **PID et numéro de séquence** | Le mécanisme de l'idempotence : le broker donne au producer un identifiant (*producer ID*), et chaque lot porte un numéro de séquence par partition. Un numéro déjà reçu est ignoré. |

### Les trois niveaux d'`acks`

| `acks` | Le producer attend… | Si le leader tombe juste après | Usage |
| --- | --- | --- | --- |
| `0` | Rien : il n'attend aucune réponse. | Le message peut être perdu, **sans aucune erreur** visible. | Métriques, journaux dont la perte est acceptable. |
| `1` | L'écriture sur le **leader** seulement. | Perdu si le leader tombe avant que les followers l'aient copié. | Compromis latence / durabilité. |
| `all` (ou `-1`) | L'écriture sur **toutes les copies de l'ISR**, qui doivent être au moins `min.insync.replicas`. | Pas de perte : une copie à jour devient leader. | Données importantes. Valeur par défaut depuis Kafka 3.0. |

La combinaison recommandée pour ne rien perdre tout en tolérant une panne : **RF = 3, `min.insync.replicas=2`, `acks=all`**.

---

## Partie A — Commandes natives

> **Noms d'options depuis Kafka 4.2.** Les outils console utilisent `--command-property` pour passer un réglage au producer (anciennement `--producer-property`) et `--command-config` pour lui donner un fichier de réglages (anciennement `--producer.config` ou `--producer-props`). Les anciens noms, que vous verrez dans beaucoup de tutoriels, fonctionnent encore en Kafka 4.x avec un avertissement.

### Étape 1 — Préparer les topics

```bash
# Le topic principal de l'atelier
kafka-topics.sh --bootstrap-server $BS --create --topic paiements --partitions 3 --replication-factor 3

# Le même, mais qui exige que les 3 copies soient à jour pour accepter une écriture
kafka-topics.sh --bootstrap-server $BS --create --topic paiements-strict --partitions 3 --replication-factor 3 \
  --config min.insync.replicas=3

# Un topic pour les tests de performance
kafka-topics.sh --bootstrap-server $BS --create --topic perf-test --partitions 3 --replication-factor 3
```

`--config min.insync.replicas=3` fixe un réglage propre au topic dès sa création (atelier 2, étape 8).

Vérifiez la valeur de `min.insync.replicas` des deux premiers topics :

```bash
kafka-topics.sh --bootstrap-server $BS --describe --topic paiements | head -1
kafka-topics.sh --bootstrap-server $BS --describe --topic paiements-strict | head -1
```

`head -1` n'affiche que la première ligne, celle du résumé du topic.

**Ce que vous devez voir** : `min.insync.replicas=2` pour `paiements` (valeur du cluster, fixée à l'atelier 1) et `min.insync.replicas=3` pour `paiements-strict`.

> **Pourquoi `min.insync.replicas=3` ?** Le cas d'école est : RF = 3, `min.insync.replicas=2`, et **deux** nœuds en panne. Mais dans notre cluster, chaque nœud est aussi contrôleur : arrêter deux nœuds ferait perdre la majorité du quorum KRaft (atelier 1), et plus aucune décision ne pourrait être prise dans le cluster. Avec `min.insync.replicas=3`, **un seul** nœud arrêté suffit pour observer le même mécanisme, sans casser le quorum.

### Étape 2 — Choisir le niveau d'`acks` avec le producer console

Envoyez quelques messages avec chacun des trois niveaux :

```bash
kafka-console-producer.sh --bootstrap-server $BS --topic paiements --command-property acks=0
```

Tapez `paiement acks 0`, puis quittez avec `Ctrl+C`. Recommencez avec `acks=1`, puis `acks=all`, en adaptant le texte du message.

- `--command-property acks=0` passe le réglage `acks` au producer de la console.

Relisez le topic :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic paiements --from-beginning --timeout-ms 5000
```

**Ce que vous devez observer** : les trois messages sont là. Quand tout va bien, les trois niveaux donnent le même résultat : la différence porte sur la **latence** (étape 3) et sur le comportement **en cas de panne** (étape 4).

Le producer console n'affiche pas les accusés de réception. Un autre outil fourni avec Kafka, le **producer vérifiable**, affiche le résultat de chaque envoi :

```bash
kafka-verifiable-producer.sh --bootstrap-server $BS --topic paiements --max-messages 3 --acks -1
kafka-verifiable-producer.sh --bootstrap-server $BS --topic paiements --max-messages 3 --acks 0
```

- `--max-messages 3` : envoyer 3 messages puis s'arrêter.
- `--acks -1` : l'équivalent de `acks=all` ; `--acks 0` : aucun accusé de réception.

L'outil écrit une ligne JSON par événement. **Exemple de lignes** (raccourcies) :

```
{"name":"producer_send_success","topic":"paiements","partition":1,"offset":4,"key":null,"value":"0",...}
{"name":"producer_send_success","topic":"paiements","partition":1,"offset":-1,"key":null,"value":"0",...}
```

**Ce que vous devez observer** : avec `--acks -1`, chaque envoi réussi indique sa partition et son offset ; avec `--acks 0`, l'offset vaut **-1**, car le broker ne répond pas. Le producer ne sait même pas si le message a été écrit. Pour aller plus loin, message par message et avec la gestion des erreurs, il faut du code : c'est la partie B.

### Étape 3 — Mesurer le coût de chaque niveau d'`acks`

Kafka fournit un outil de test de performance du producer. Ouvrez d'abord l'un des fichiers de réglages :

```bash
cat config/acks-1.properties
```

```properties
bootstrap.servers=localhost:9092,localhost:9192,localhost:9292
acks=1
enable.idempotence=false
```

L'idempotence exige `acks=all` : on la désactive explicitement pour les tests avec `acks=0` et `acks=1`.

Lancez le test pour chaque niveau :

```bash
kafka-producer-perf-test.sh --topic perf-test --num-records 200000 --record-size 200 \
  --throughput -1 --command-config config/acks-0.properties

kafka-producer-perf-test.sh --topic perf-test --num-records 200000 --record-size 200 \
  --throughput -1 --command-config config/acks-1.properties

kafka-producer-perf-test.sh --topic perf-test --num-records 200000 --record-size 200 \
  --throughput -1 --command-config config/acks-all.properties
```

| Option | Rôle |
| --- | --- |
| `--num-records 200000` | Nombre de messages à envoyer. |
| `--record-size 200` | Taille de chaque message, en octets. |
| `--throughput -1` | Aucune limite de débit : envoyer le plus vite possible. |
| `--command-config <fichier>` | Le fichier de réglages du producer. |

**Exemple de dernière ligne affichée** (vos valeurs dépendront de votre machine) :

```
200000 records sent, 95238.1 records/sec (18.17 MB/sec), 120.45 ms avg latency, 450.00 ms max latency, 110 ms 50th, 300 ms 95th, 400 ms 99th, 440 ms 99.9th.
```

| Valeur | Signification |
| --- | --- |
| `records/sec`, `MB/sec` | Le débit obtenu. |
| `avg latency` | Le temps moyen entre l'envoi d'un message et son accusé de réception. |
| `50th`, `95th`, `99th` | Les **percentiles** : 99 % des messages ont été acquittés en moins de la valeur `99th`. On surveille surtout les percentiles élevés, qui montrent les pires cas. |

**Remplissez ce tableau** avec vos résultats :

| `acks` | Débit (records/sec) | Latence moyenne (ms) | Latence 99e percentile (ms) |
| --- | --- | --- | --- |
| 0 | | | |
| 1 | | | |
| all | | | |

**Ce que vous devez observer** : la latence augmente de `acks=0` à `acks=all`, car le producer attend davantage de confirmations. Sur un seul ordinateur, les écarts restent faibles : le réseau entre les nœuds est quasiment instantané. Sur de vraies machines distantes, l'écart serait plus net.

> Avec `acks=0`, le producer ne reçoit aucune réponse : la « latence » mesurée est seulement le temps d'envoi, sans aucune garantie d'écriture.

### Étape 4 — `min.insync.replicas` à l'épreuve d'une panne

On reproduit la situation où le cluster n'a plus assez de copies à jour pour garantir une écriture sûre.

**Arrêtez le nœud 3** :

```bash
~/kafka-ateliers/KAFKA_PYTHON/atelier-01-installation/scripts/07_arreter_noeud.sh 3
kafka-topics.sh --bootstrap-server $BS --describe --topic paiements-strict
```

**Ce que vous devez voir** : `Isr` ne contient plus que 2 nœuds par partition. Or `paiements-strict` exige 3 copies à jour.

**Écrivez avec `acks=all`**, en raccourcissant les délais pour ne pas attendre 2 minutes :

```bash
kafka-console-producer.sh --bootstrap-server $BS --topic paiements-strict \
  --command-property acks=all \
  --command-property request.timeout.ms=5000 \
  --command-property delivery.timeout.ms=10000
```

- `request.timeout.ms=5000` : attendre 5 secondes la réponse à une requête.
- `delivery.timeout.ms=10000` : abandonner un message après 10 secondes au total, nouveaux essais compris.

Tapez `paiement important`, puis attendez une dizaine de secondes.

**Ce que vous devez voir** : des avertissements contenant `NOT_ENOUGH_REPLICAS` (le producer réessaie), puis une erreur finale (`NotEnoughReplicasException`, ou `TimeoutException` qui signale que le délai de 10 secondes est épuisé). Le message **n'a pas été écrit**, et le producer le sait.

Quittez avec `Ctrl+C`. **Écrivez maintenant avec `acks=1`** :

```bash
kafka-console-producer.sh --bootstrap-server $BS --topic paiements-strict --command-property acks=1
```

Tapez `paiement moins important`, puis quittez.

**Ce que vous devez voir** : aucune erreur. Avec `acks=1`, seul le leader doit confirmer : `min.insync.replicas` ne s'applique pas. Le message est écrit, mais sur 2 copies seulement, alors que le topic en exigeait 3.

**Écrivez enfin sur `paiements`** (`min.insync.replicas=2`) avec `acks=all` :

```bash
kafka-console-producer.sh --bootstrap-server $BS --topic paiements --command-property acks=all
```

**Ce que vous devez voir** : aucune erreur. L'ISR compte 2 copies, ce qui suffit. C'est la configuration recommandée : une panne est tolérée sans perte ni interruption.

**Redémarrez le nœud 3** :

```bash
~/kafka-ateliers/KAFKA_PYTHON/atelier-01-installation/scripts/05_demarrer_cluster.sh 3
```

Une fois le nœud revenu dans l'ISR, les écritures avec `acks=all` sur `paiements-strict` fonctionnent à nouveau.

Faisons le bilan :

| Configuration | Nœuds en panne tolérés pour **écrire** | Pour **lire** | Risque |
| --- | --- | --- | --- |
| RF = 3, `min.insync.replicas=1`, `acks=all` | 2 | 2 | Une écriture peut n'exister qu'en un exemplaire : perte possible. |
| RF = 3, `min.insync.replicas=2`, `acks=all` | 1 | 2 | **Recommandé** : durabilité et disponibilité. |
| RF = 3, `min.insync.replicas=3`, `acks=all` | 0 | 2 | La moindre panne bloque les écritures. |
| RF = 3, `acks=1` | 2 | 2 | Perte possible si le leader tombe avant la copie. |

> **À retenir** : quand l'ISR est trop petit, Kafka **préfère refuser** une écriture plutôt que de la confirmer sans pouvoir la garantir. Les lectures, elles, continuent.

### Étape 5 — L'idempotence : voir les numéros de séquence

Un doublon peut apparaître ainsi : le broker écrit le lot, mais son accusé de réception se perd sur le réseau ; le producer, sans réponse, renvoie le lot, qui est écrit une seconde fois. L'idempotence l'empêche : chaque lot porte l'identifiant du producer (**PID**) et un **numéro de séquence** ; le broker ignore un numéro qu'il a déjà reçu.

Provoquer une perte d'accusé de réception demande des outils réseau avancés. En revanche, on peut **voir** le PID et les numéros de séquence dans les fichiers du broker.

Envoyez deux messages avec un producer idempotent :

```bash
printf 'idempotent-1\nidempotent-2\n' | kafka-console-producer.sh --bootstrap-server $BS --topic paiements \
  --command-property acks=all --command-property enable.idempotence=true
```

`printf` écrit les deux lignes, transmises au producer par le `|`. `acks=all` et `enable.idempotence=true` sont les valeurs par défaut du client Java depuis Kafka 3.0 ; on les écrit ici pour que le test ne dépende pas des réglages propres à l'outil console.

Puis deux messages avec l'idempotence désactivée :

```bash
cat config/producteur-sans-idempotence.properties
printf 'sans-idempotence-1\nsans-idempotence-2\n' | kafka-console-producer.sh --bootstrap-server $BS \
  --topic paiements --command-config config/producteur-sans-idempotence.properties
```

Affichez l'en-tête des lots d'une partition avec l'outil de lecture des segments :

```bash
kafka-dump-log.sh --files ~/kafka-data/node-1/paiements-0/00000000000000000000.log | grep baseOffset
```

- `kafka-dump-log.sh` lit directement un fichier de segment sur le disque.
- `grep baseOffset` ne garde que les lignes qui décrivent un lot.
- Les messages sans clé se répartissent entre les partitions : si `paiements-0` ne contient pas vos derniers messages, regardez `paiements-1` et `paiements-2`.

**Exemple de lignes** (raccourcies) :

```
baseOffset: 3 lastOffset: 4 count: 2 baseSequence: 0 lastSequence: 1 producerId: 2001 producerEpoch: 0 ... compresscodec: none ...
baseOffset: 5 lastOffset: 6 count: 2 baseSequence: -1 lastSequence: -1 producerId: -1 producerEpoch: -1 ... compresscodec: none ...
```

| Champ | Signification |
| --- | --- |
| `baseOffset`, `lastOffset`, `count` | Le premier et le dernier offset du lot, et son nombre de messages. |
| `producerId` | Le PID attribué au producer idempotent ; `-1` pour un producer non idempotent. |
| `baseSequence`, `lastSequence` | Les numéros de séquence du lot ; `-1` sans idempotence. |
| `compresscodec` | La compression du lot (étape 6). |

**Ce que vous devez observer** : les lots du producer idempotent portent un `producerId` et des numéros de séquence ; ceux du producer non idempotent portent `-1`. Les messages envoyés à l'étape 2 avec `acks=0` ou `acks=1` ont aussi `producerId: -1` : quand `acks` n'est pas `all`, le producer Java désactive l'idempotence de lui-même.

> **Limites de l'idempotence** : elle protège des doublons dus aux **nouveaux essais du producer**, pour une partition, pendant la vie du producer. Elle ne protège pas d'un programme qui appelle deux fois `send()` avec le même contenu, ni d'un producer redémarré (il reçoit un nouveau PID). Le chapitre 4 du cours présente les transactions et la déduplication côté consumer.

### Étape 6 — Augmenter le débit : lots et compression

Comparez cinq configurations avec le test de performance (`acks=all` dans toutes) :

```bash
for f in lot-linger0 lot-linger20 lot-gros lot-lz4 lot-zstd; do
  echo "=== $f ==="
  grep -E '^(linger|batch|compression)' config/$f.properties
  kafka-producer-perf-test.sh --topic perf-test --num-records 300000 --record-size 200 \
    --throughput -1 --command-config config/$f.properties | tail -1
done
```

- La boucle `for f in ... ; do ... done` exécute les commandes pour chaque nom de fichier ; `$f` prend tour à tour chaque valeur.
- `tail -1` ne garde que la ligne de résultat final.

| Fichier | `linger.ms` | `batch.size` | Compression |
| --- | --- | --- | --- |
| `lot-linger0` | 0 | 16 Ko | aucune |
| `lot-linger20` | 20 | 16 Ko | aucune |
| `lot-gros` | 20 | 256 Ko | aucune |
| `lot-lz4` | 20 | 256 Ko | lz4 |
| `lot-zstd` | 20 | 256 Ko | zstd |

**Remplissez ce tableau** :

| Configuration | Débit (records/sec) | Débit (MB/sec) | Latence moyenne (ms) |
| --- | --- | --- | --- |
| `lot-linger0` | | | |
| `lot-linger20` | | | |
| `lot-gros` | | | |
| `lot-lz4` | | | |
| `lot-zstd` | | | |

**Ce que vous devez observer** : des lots plus gros donnent généralement un meilleur débit ; la compression réduit le volume envoyé. Les écarts dépendent beaucoup de la machine. Sur un ordinateur unique, où le réseau ne coûte presque rien, la compression peut même ralentir légèrement : son intérêt apparaît quand le réseau ou le disque sont le goulot d'étranglement.

Vérifiez que les lots du dernier test sont bien compressés :

```bash
kafka-dump-log.sh --files ~/kafka-data/node-1/perf-test-0/00000000000000000000.log | grep baseOffset | tail -3
```

**Ce que vous devez voir** : `compresscodec: zstd` et une valeur de `count` élevée (plusieurs centaines de messages par lot).

> **Règle de réglage** : définissez l'objectif (débit ou latence), modifiez **un seul paramètre à la fois**, mesurez avec une charge réaliste, puis comparez. Un test fait avec `acks=1` et RF = 1 donne des chiffres flatteurs mais trompeurs.

### Étape 7 — La configuration de référence

| Réglage | Valeur conseillée | Pourquoi |
| --- | --- | --- |
| `acks` | `all` | Aucune écriture confirmée sans copie à jour. Défaut en Java depuis Kafka 3.0. |
| `enable.idempotence` | `true` | Pas de doublon lors des nouveaux essais. Défaut en Java depuis 3.0, **pas** en Python (librdkafka). |
| `min.insync.replicas` (topic ou cluster) | 2, avec RF = 3 | Tolère une panne sans perte ni arrêt des écritures. |
| `delivery.timeout.ms` | 120 000 (défaut Java) | Laisse le temps à un leader d'être réélu. À raccourcir seulement si l'application doit réagir vite. |
| `linger.ms` | 5 à 20 | Des lots mieux remplis pour un coût de latence faible. |
| `compression.type` | `lz4` ou `zstd` | Moins de réseau et de disque. |
| `max.in.flight.requests.per.connection` | 5 au plus (défaut) | Avec l'idempotence, l'ordre est conservé jusqu'à 5 requêtes en parallèle. |

### Récapitulatif des commandes natives

| Besoin | Commande |
| --- | --- |
| Créer un topic avec un réglage propre | `kafka-topics.sh --create ... --config min.insync.replicas=3` |
| Passer un réglage au producer console | `kafka-console-producer.sh ... --command-property acks=all` |
| Donner un fichier de réglages | `--command-config <fichier>` |
| Voir le résultat de chaque envoi | `kafka-verifiable-producer.sh --topic <t> --max-messages <n> --acks -1` |
| Test de performance du producer | `kafka-producer-perf-test.sh --topic <t> --num-records <n> --record-size <octets> --throughput -1 --command-config <fichier>` |
| Lire les en-têtes des lots sur le disque | `kafka-dump-log.sh --files <dossier-partition>/00000000000000000000.log` |
| Arrêter / redémarrer un nœud | `.../atelier-01-installation/scripts/07_arreter_noeud.sh N` / `05_demarrer_cluster.sh N` |

---

## Partie B — Code Python

Le producer console cache l'essentiel : on ne voit ni les accusés de réception, ni les erreurs détaillées, ni les statistiques. Le code les rend visibles. Le cluster doit être démarré, avec les topics de l'étape 1.

### B.1 Les fichiers de l'atelier

```bash
cd ~/kafka-ateliers/KAFKA_PYTHON
source .venv/bin/activate
cd atelier-03-producers
```

| Fichier | Rôle |
| --- | --- |
| `producteur_acks.py` | Envoie quelques messages avec le niveau d'`acks` choisi et affiche l'accusé de réception de chacun. |
| `producteur_fiable.py` | Un producer configuré pour ne rien perdre, qui envoie en continu et distingue les types d'erreurs. |
| `mesure_batching.py` | Compare plusieurs réglages de lots et de compression, avec les statistiques internes de la bibliothèque. |

**Deux différences importantes avec Java**, car `confluent-kafka` repose sur `librdkafka` :

| Réglage | Client Java | `confluent-kafka` (librdkafka) |
| --- | --- | --- |
| `enable.idempotence` | `true` par défaut depuis Kafka 3.0 | **`false` par défaut** : à activer explicitement |
| `delivery.timeout.ms` | 120 000 ms (2 min) | 300 000 ms (5 min) |

C'est pourquoi les programmes de l'atelier fixent toujours ces réglages eux-mêmes.

### B.2 Voir chaque accusé de réception : `producteur_acks.py`

```python
producer = Producer({
    "bootstrap.servers": BOOTSTRAP,
    "acks": acks,                          # "0", "1" ou "all"
    "enable.idempotence": acks == "all",   # l'idempotence exige acks=all
})

def accuse_reception(erreur, message):
    message.latency()                      # secondes entre produce() et l'accusé de réception
    message.partition(), message.offset()

producer.produce(topic, key=..., value=..., on_delivery=accuse_reception)
producer.poll(0)
```

| Notion | Explication |
| --- | --- |
| Callback (`on_delivery`) | La fonction appelée à la réception de l'accusé, ou de l'erreur. Elle doit rester rapide. |
| `poll(0)` | En Python, les callbacks ne sont pas appelés tout seuls : ils le sont pendant `poll()` ou `flush()`. Un producer qui envoie en boucle doit donc appeler `poll(0)` régulièrement. Le `0` signifie « ne pas attendre ». |
| `message.latency()` | Le temps entre `produce()` et l'accusé de réception, mesuré par la bibliothèque. |

Lancez-le avec chacun des trois niveaux :

```bash
python producteur_acks.py 0 paiements 10
python producteur_acks.py 1 paiements 10
python producteur_acks.py all paiements 10
```

**Exemple de résultat avec `acks=all`** :

```
Envoi de 10 messages dans paiements avec acks=all

  paiement n°1   partition 0, offset 12    (14.20 ms)
  paiement n°2   partition 2, offset 7     (3.05 ms)
  ...
Temps de réponse moyen : 3.80 ms
```

**Ce que vous devez observer** :

- Avec `acks=0`, l'offset est une **valeur négative** : le broker ne répond pas, la bibliothèque ignore où le message a été écrit, et même s'il l'a été.
- Le premier message est plus lent que les suivants : il inclut la connexion au cluster et la lecture des métadonnées.
- Le temps de réponse moyen augmente légèrement de `acks=0` à `acks=all`.

**Rejouez la panne de l'étape 4** : arrêtez le nœud 3, puis lancez `python producteur_acks.py all paiements-strict 5`. Chaque message finit en `ÉCHEC`, après le délai de livraison (5 minutes par défaut dans ce programme : interrompez-le avec `Ctrl+C` et passez à B.3, qui le raccourcit). Lancez ensuite `python producteur_acks.py 1 paiements-strict 5` : tout passe. Redémarrez le nœud 3.

### B.3 Un producer fiable : `producteur_fiable.py`

Ce programme rassemble la configuration de référence de l'étape 7 et envoie un paiement toutes les 500 ms jusqu'à `Ctrl+C`.

```python
producer = Producer({
    "bootstrap.servers": BOOTSTRAP,
    "partitioner": "murmur2_random",
    "acks": "all",
    "enable.idempotence": True,
    "request.timeout.ms": 5000,
    "delivery.timeout.ms": 15000,       # raccourci pour le TP
    "linger.ms": 10,
    "compression.type": "lz4",
})
```

**Les erreurs** sont classées dans le callback :

```python
nature = "passagère" if erreur.retriable() else "définitive"
print(erreur.name(), erreur.str())
```

| Notion | Explication |
| --- | --- |
| `KafkaError` | L'objet erreur reçu par le callback. `name()` donne son code (par exemple `_MSG_TIMED_OUT`), `str()` sa description. Les codes qui commencent par `_` sont des erreurs **locales**, détectées par la bibliothèque elle-même. |
| `retriable()` | Indique si un nouvel essai a une chance de réussir. Les erreurs passagères (ISR trop petit, leader en cours d'élection) sont **réessayées automatiquement** jusqu'à `delivery.timeout.ms` ; le callback ne reçoit qu'une erreur finale. |
| `BufferError` | Levée par `produce()` quand la file d'envoi locale est pleine : le cluster ne suit plus. Le programme appelle alors `poll(1)` pour laisser partir des messages, puis continue. |
| `flush()` en fin de programme | Envoie les messages encore en attente. Sans lui, les derniers messages seraient perdus. `flush()` renvoie le nombre de messages restés non envoyés. |

**Le scénario à jouer** (deux terminaux) :

1. Terminal 1 : lancez le programme sur `paiements-strict`.
   ```bash
   python producteur_fiable.py
   ```
   **Ce que vous devez voir** : des lignes `OK`, avec partition et offset.
2. Terminal 2 : arrêtez le nœud 3 (`.../07_arreter_noeud.sh 3`).
   **Ce que vous devez voir** dans le terminal 1 : les `OK` s'arrêtent, car la bibliothèque réessaie en silence. Après 15 secondes, les premiers messages passent en `ÉCHEC ... _MSG_TIMED_OUT : Local: Message timed out`. Le délai de livraison est épuisé ; la bibliothèque classe cette erreur finale comme définitive, puisqu'elle a déjà fait tous ses essais.
3. Terminal 2 : redémarrez le nœud 3 (`.../05_demarrer_cluster.sh 3`).
   **Ce que vous devez voir** : dès que le nœud est revenu dans l'ISR, les `OK` reprennent. Les messages envoyés moins de 15 secondes avant le retour du nœud sont écrits sans erreur : la bibliothèque les a réessayés à votre place.
4. Terminal 1 : `Ctrl+C`. Le bilan affiche le nombre de messages réussis, échoués et non envoyés.

Relancez le scénario sur `paiements` (`python producteur_fiable.py paiements`) : avec `min.insync.replicas=2`, l'arrêt du nœud 3 ne provoque **aucun** échec.

> **Que faire d'un message en échec ?** Le programme se contente de l'afficher. Une vraie application le journalise, le met de côté pour le renvoyer plus tard (dans un fichier ou une base), ou s'arrête si la perte est inacceptable. Le chapitre 5 du cours traite des stratégies de reprise.

### B.4 Mesurer les lots : `mesure_batching.py`

Le programme envoie 100 000 messages avec cinq configurations et lit les **statistiques** internes de la bibliothèque :

```python
def recevoir_stats(texte_json):
    statistiques.update(json.loads(texte_json))

producer = Producer({..., "statistics.interval.ms": 500, "stats_cb": recevoir_stats})
lot_moyen = statistiques["topics"]["perf-test"]["batchsize"]["avg"]
```

| Notion | Explication |
| --- | --- |
| `statistics.interval.ms` et `stats_cb` | Toutes les 500 ms, la bibliothèque envoie à la fonction `stats_cb` un document JSON qui décrit son état : files d'attente, lots, nouveaux essais, latences par broker… |
| `batchsize` | La taille des lots envoyés pour le topic, en octets, **après compression** : la compression fait donc baisser cette valeur. |
| `queue.buffering.max.messages` | La taille de la file d'envoi locale. Elle est agrandie pour le test, qui envoie très vite. |

```bash
python mesure_batching.py
```

**Exemple de résultat** (les chiffres dépendent de la machine) :

```
Configuration               Débit (msg/s)  Lot moyen (oct.)
linger=0, 16 Ko, aucune            150000              8000
linger=20, 16 Ko, aucune           200000             16000
linger=20, 256 Ko, aucune          260000            140000
linger=20, 256 Ko, lz4             250000             20000
linger=20, 256 Ko, zstd            230000             10000
```

**Ce que vous devez observer** : avec `linger.ms=20`, les lots se remplissent davantage ; avec `batch.size=256 Ko`, ils grossissent encore. Avec la compression, la taille des lots chute, car les messages sont répétitifs, comme le sont souvent les données JSON réelles. En Python, le débit dépend aussi de la boucle `produce()` elle-même : comparez les configurations entre elles plutôt qu'avec Java.

### B.5 Exercices

1. Dans `producteur_fiable.py`, supprimez la ligne `delivery.timeout.ms`. Rejouez la panne pendant 30 secondes : combien de messages échouent ? Pourquoi ?
2. Mettez `enable.idempotence` à `False`, puis relancez `producteur_fiable.py` et regardez les lots avec `kafka-dump-log.sh` (étape 5) : que valent `producerId` et `baseSequence` ?
3. Dans `mesure_batching.py`, affichez aussi `statistiques["topics"][TOPIC]["batchcnt"]["avg"]`, le nombre moyen de messages par lot.
4. Envoyez avec `producteur_acks.py` un message de 2 Mo (`b"x" * 2_000_000`). Quelle erreur obtenez-vous ? Est-elle passagère ou définitive ? *(Indice : réglages `message.max.bytes` côté producer et côté broker.)*

---

## Erreurs fréquentes

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| Avertissement sur une option dépréciée (`--producer-property`, `--producer-props`…) | Ancien nom d'option, remplacé en Kafka 4.2. | Utilisez `--command-property` ou `--command-config`. L'ancien nom fonctionne encore en 4.x. |
| `NotEnoughReplicas` ou `NOT_ENOUGH_REPLICAS` | `acks=all` et l'ISR compte moins de copies que `min.insync.replicas`. | Redémarrez le nœud manquant ; vérifiez l'ISR avec `kafka-topics.sh --describe`. Ne baissez pas `min.insync.replicas` sans mesurer le risque de perte. |
| Erreur de configuration : l'idempotence exige `acks=all` | `enable.idempotence=true` réglé explicitement avec `acks=0` ou `acks=1`. | Mettez `acks=all`, ou désactivez explicitement l'idempotence. |
| Le producer semble bloqué pendant une panne, puis échoue | Il réessaie jusqu'à `delivery.timeout.ms` (2 min en Java, 5 min en Python). | Comportement normal. Raccourcissez le délai si l'application doit réagir plus vite. |
| Les derniers messages n'arrivent jamais | Le programme s'est terminé sans `flush()` ni `close()`. | Appelez toujours `close()` (Java) ou `flush()` (Python) avant de quitter. |
| En Python, les callbacks ne s'affichent pas | `poll()` n'est jamais appelé pendant la boucle d'envoi. | Appelez `producer.poll(0)` après chaque `produce()`. |
| `BufferError` en Python, ou `send()` qui bloque en Java | La file d'envoi locale est pleine : le cluster ne suit pas. | Ralentissez, appelez `poll()`, ou agrandissez la file (`queue.buffering.max.messages` en Python, `buffer.memory` en Java). |
| Erreur de message trop gros | Le message dépasse `max.request.size` (Java) ou `message.max.bytes` (producer ou broker). | Réduisez ou découpez le message ; un message Kafka est fait pour quelques Ko, pas pour des fichiers. |
| `kafka-dump-log.sh` n'affiche pas vos messages | Ils sont dans une autre partition. | Regardez `paiements-1` et `paiements-2`. |
| Résultats de performance très variables | Machine partagée, autres programmes actifs, premier lancement de la JVM. | Lancez chaque test deux fois et gardez le second résultat. |

---

## Résumé

- Un producer **regroupe** les messages par partition dans des **lots**, envoyés quand `linger.ms` est écoulé ou `batch.size` atteint, puis attend l'**accusé de réception**.
- `acks=0` : aucune garantie ; `acks=1` : le leader seulement ; `acks=all` : toutes les copies à jour de l'ISR. `all` est le défaut depuis Kafka 3.0.
- Avec `acks=all`, le broker **refuse** l'écriture (`NotEnoughReplicas`) si l'ISR compte moins de `min.insync.replicas` copies. La combinaison de référence est **RF = 3, `min.insync.replicas=2`, `acks=all`**.
- Les erreurs passagères sont **réessayées automatiquement** jusqu'à `delivery.timeout.ms` ; le callback ne reçoit que le résultat final.
- L'**idempotence** (PID + numéro de séquence) élimine les doublons dus aux nouveaux essais. Activée par défaut en Java, **pas** en Python.
- **`linger.ms`**, **`batch.size`** et la **compression** augmentent le débit au prix d'un peu de latence : on règle un paramètre à la fois, en mesurant.
- Un producer fiable : un callback qui traite les erreurs, et un `close()` ou `flush()` avant de quitter.

## Questions de vérification

1. Avec `acks=0`, pourquoi l'offset renvoyé est-il inconnu ?
2. RF = 3, `min.insync.replicas=2`, `acks=all`. Un nœud tombe. Les écritures continuent-elles ? Et si un deuxième nœud tombe ?
3. Avec `acks=1`, dans quel cas précis un message confirmé peut-il être perdu ?
4. Un accusé de réception se perd sur le réseau et le producer renvoie le lot. Que fait le broker si l'idempotence est activée ? Et sinon ?
5. Pourquoi augmenter `linger.ms` peut-il **améliorer** le débit sans dégrader beaucoup la latence ?

<details>
<summary>Réponses</summary>

1. Le broker ne renvoie aucune réponse : le producer ne sait ni où ni même si le message a été écrit.
2. Avec un nœud en panne, l'ISR compte 2 copies, autant que `min.insync.replicas` : les écritures continuent. Avec deux nœuds en panne, l'ISR tombe à 1 : les écritures sont refusées (`NotEnoughReplicas`), mais les lectures continuent.
3. Le leader confirme l'écriture puis tombe avant que les followers l'aient copiée ; un follower qui ne l'a pas devient leader : le message est perdu.
4. Avec l'idempotence, le broker reconnaît le numéro de séquence déjà reçu : il ignore le lot en double et renvoie un accusé de réception. Sans idempotence, il l'écrit une seconde fois : doublon.
5. Les messages sont envoyés en moins de requêtes, mieux remplies et mieux compressées : moins de travail par message pour le producer, le réseau et le broker. L'attente ajoutée (quelques millisecondes) est souvent compensée par des requêtes moins nombreuses et moins encombrées.

</details>

## Bonus

### Bonus 1 — Limiter le débit d'un test

`--throughput` limite le débit du test de performance, en messages par seconde. Mesurez la latence à débit **constant**, plus proche d'une charge réelle qu'un envoi « le plus vite possible » :

```bash
kafka-producer-perf-test.sh --topic perf-test --num-records 60000 --record-size 200 \
  --throughput 2000 --command-config config/acks-all.properties
```

Comparez la latence au 99e percentile avec celle de l'étape 3 : à débit modéré, elle est bien plus faible, car les files d'attente restent vides.

### Bonus 2 — Pour le projet Vélib

Le producer du projet interroge l'API JCDecaux et envoie l'état de chaque station. Avec ce que vous savez maintenant :

- Quel niveau d'`acks` choisir, sachant qu'un état manqué sera remplacé une minute plus tard ?
- Faut-il activer l'idempotence ?
- Quels réglages de lot et de compression conviennent à un envoi de plusieurs milliers de stations d'un coup, toutes les minutes ?

---

*Atelier suivant : **Atelier 4 — Consumers, consumer groups et offsets**.*

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur.*
