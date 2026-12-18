# Atelier 4 — Consumers, consumer groups et offsets

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](../LICENCE.md)).

| Durée | Niveau | Chapitres du cours | Version Java |
| --- | --- | --- | --- |
| 2 h 30 (1 h 30 de commandes + 1 h de code) | Débutant à intermédiaire | Chapitre 2 : consumers, groupes, offsets, rebalancing · Chapitre 4 : sémantiques de livraison | Java 17 · kafka-clients 4.4.0 |

## Objectifs

À la fin de cet atelier, vous saurez :

1. Expliquer ce qu'est un **consumer group** et comment ses membres se partagent les partitions.
2. Démontrer que **deux consumers d'un même groupe ne lisent jamais la même partition**, et qu'un consumer en trop reste inactif.
3. Faire lire un même topic par **plusieurs groupes indépendants**.
4. Distinguer l'**offset de fin**, l'**offset validé** (*committed offset*) et le **lag**, et les lire avec `kafka-consumer-groups.sh`.
5. **Réinitialiser** les offsets d'un groupe pour relire des messages.
6. Choisir entre **commit automatique** et **commit manuel**, et comprendre les risques de perte et de doublon.
7. Utiliser le **nouveau protocole de groupe** de Kafka 4 (KIP-848).

## Prérequis

- **Ateliers 1 à 3 terminés.** Le cluster de 3 nœuds est démarré :

  ```bash
  cd ~/kafka-ateliers/KAFKA_JAVA/atelier-01-installation
  ./scripts/05_demarrer_cluster.sh
  ```

- Cet atelier utilise **jusqu'à 5 terminaux en même temps** : un producer et plusieurs consumers. Dans chaque nouveau terminal :

  ```bash
  export BS=localhost:9092,localhost:9192,localhost:9292
  cd ~/kafka-ateliers/KAFKA_JAVA/atelier-04-consumers
  ```

  Un terminal à onglets (ou l'outil `tmux`) facilite le travail.

> Avec l'option Docker de l'atelier 1, lancez les commandes avec `docker exec -it kafka-1 /opt/kafka/bin/...` et `--bootstrap-server kafka-1:19092`.

## Déroulé

| Partie | Contenu | Durée |
| --- | --- | --- |
| Notions | Groupes, offsets, commit, rééquilibrage | 15 min |
| Partie A | Commandes natives, en 8 étapes | 1 h 15 |
| Partie B | Code Java : rééquilibrage visible, commit manuel avec plantage simulé, inspection d'un groupe | 1 h |
| Fin | Erreurs fréquentes, résumé, questions, bonus | — |

---

## Les notions à connaître

| Notion | Explication |
| --- | --- |
| **Consumer** | Un programme qui lit les messages d'un ou plusieurs topics, en appelant `poll()` en boucle. |
| **Consumer group** | Un ensemble de consumers qui portent le même `group.id` et se **partagent** le travail : chaque partition du topic est confiée à **un seul** membre du groupe. |
| **`group.id`** | Le nom du groupe. C'est lui qui identifie « l'application » qui lit, par exemple `facturation`. |
| **Attribution** (*assignment*) | La répartition des partitions entre les membres du groupe. |
| **Rééquilibrage** (*rebalance*) | La nouvelle répartition des partitions quand un membre arrive, part ou ne donne plus signe de vie, ou quand des partitions sont ajoutées. |
| **Coordinateur de groupe** | Le broker qui gère un groupe : il connaît ses membres, déclenche les rééquilibrages et stocke ses offsets. |
| **Offset de fin** (*log-end offset*) | Le prochain offset qui sera écrit dans une partition : elle contient donc les offsets de 0 à « fin − 1 ». |
| **Position** | L'offset du prochain message que **ce consumer** va lire. Elle n'existe qu'en mémoire, dans le consumer. |
| **Offset validé** (*committed offset*) | La position que le **groupe** a enregistrée dans Kafka : « tout ce qui précède a été traité ». Après un redémarrage ou un rééquilibrage, la lecture reprend à cet offset. |
| **Commit** | L'action d'enregistrer un offset validé. **Automatique** : le consumer valide sa position toutes les 5 secondes (`enable.auto.commit=true`, par défaut). **Manuel** : le programme valide lui-même, après son traitement. |
| **`__consumer_offsets`** | Le topic interne où Kafka stocke les offsets validés de tous les groupes. |
| **Lag** | Le retard du groupe sur une partition : `offset de fin − offset validé`. Un lag qui grandit signifie que le groupe ne suit plus. |
| **`auto.offset.reset`** | Où commencer quand le groupe **n'a aucun offset validé** : `earliest` (au début), `latest` (à la fin, défaut), `none` (erreur). Il ne s'applique **que dans ce cas**. |
| **Protocole de groupe** | La façon dont les membres et le coordinateur organisent les rééquilibrages : `classic` (historique) ou `consumer` (nouveau protocole de Kafka 4.0, dit KIP-848). |

**Ce que vous allez observer** : un topic de 3 partitions, lu par deux groupes.

```
                           Topic commandes-groupes
                   Partition 0      Partition 1      Partition 2
                        │                │                │
 Groupe "facturation"   ▼                ▼                ▼
                   Consumer A       Consumer B       Consumer C       Consumer D
                                                                      (inactif : plus de
                                                                       partition libre)

 Groupe "analytique"    ▼                ▼                ▼
                   └─────────────── Consumer E ───────────────┘   lit TOUT, indépendamment
```

- Dans le groupe `facturation`, chaque partition est lue par **un seul** consumer. Avec 3 partitions, le 4e consumer reste inactif : il attend qu'une partition se libère.
- Le groupe `analytique` a ses propres offsets : il lit tous les messages, sans gêner `facturation`.
- Le **parallélisme maximal d'un groupe est donc égal au nombre de partitions** du topic.

### Les trois sémantiques de livraison

L'endroit du commit, avant ou après le traitement, détermine ce qui arrive en cas de panne :

| Sémantique | Commit… | En cas de plantage pendant le traitement | Risque |
| --- | --- | --- | --- |
| **Au plus une fois** (*at-most-once*) | **avant** le traitement | Le message est considéré comme traité, mais ne l'a pas été. | Perte |
| **Au moins une fois** (*at-least-once*) | **après** le traitement | Le message est relu et retraité au redémarrage. | Doublon |
| **Exactement une fois** (*exactly-once*) | dans une **transaction** avec les écritures | — | Limité aux flux Kafka vers Kafka (chapitre 4) |

La pratique courante est « au moins une fois », avec un traitement **idempotent** : traiter deux fois le même message ne doit pas avoir d'effet en double. Par exemple, une mise à jour avec la clé de la commande plutôt qu'un ajout.

---

## Partie A — Commandes natives

> **Noms d'options depuis Kafka 4.2** : pour le consumer console, `--formatter-property` remplace `--property` et `--command-property` remplace `--consumer-property`. Les anciens noms fonctionnent encore en Kafka 4.x avec un avertissement.

### Étape 1 — Préparer le topic et un flux continu de messages

```bash
kafka-topics.sh --bootstrap-server $BS --create --topic commandes-groupes --partitions 3 --replication-factor 3
```

Ouvrez le **terminal P** (comme *Producer*) et lancez le script qui envoie une commande toutes les demi-secondes, avec une clé de `client-1` à `client-6` :

```bash
./scripts/produire_en_continu.sh
```

Le script génère des lignes `client-N:commande n°X` et les envoie au producer console, avec les options `parse.key` vues à l'atelier 2. **Laissez-le tourner** pendant toute la partie A ; vous l'arrêterez avec `Ctrl+C` quand l'énoncé le demandera.

### Étape 2 — Un premier consumer dans un groupe

Dans le **terminal A**, lancez un consumer dans le groupe `facturation` :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-groupes --group facturation \
  --formatter-property print.partition=true --formatter-property print.key=true
```

- `--group facturation` : le consumer rejoint le groupe `facturation`. Sans cette option, l'outil console crée un groupe au nom aléatoire (`console-consumer-12345`).
- `print.partition` et `print.key` affichent la partition et la clé de chaque message.

**Ce que vous devez voir** : après quelques secondes, les nouvelles commandes s'affichent, venant des **3 partitions** (`Partition:0`, `1` et `2`). Seul dans son groupe, ce consumer reçoit toutes les partitions.

Remarquez qu'il n'affiche **pas** les messages envoyés avant son lancement. Le groupe `facturation` est nouveau, il n'a aucun offset validé : `auto.offset.reset` s'applique, et sa valeur par défaut pour l'outil console est `latest`, la fin du topic.

Dans un autre terminal, listez les groupes et décrivez `facturation` :

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --list
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group facturation
```

**Exemple de résultat** :

```
GROUP        TOPIC              PARTITION  CURRENT-OFFSET  LOG-END-OFFSET  LAG  CONSUMER-ID                     HOST        CLIENT-ID
facturation  commandes-groupes  0          41              42              1    console-consumer-6b0e...        /127.0.0.1  console-consumer
facturation  commandes-groupes  1          38              38              0    console-consumer-6b0e...        /127.0.0.1  console-consumer
facturation  commandes-groupes  2          45              46              1    console-consumer-6b0e...        /127.0.0.1  console-consumer
```

| Colonne | Signification |
| --- | --- |
| `CURRENT-OFFSET` | L'**offset validé** par le groupe sur cette partition. |
| `LOG-END-OFFSET` | L'**offset de fin** de la partition. |
| `LAG` | Le retard : `LOG-END-OFFSET − CURRENT-OFFSET`. |
| `CONSUMER-ID` | L'identifiant du membre qui lit cette partition. Ici, le même pour les 3. |
| `CLIENT-ID` | Le nom donné par le programme (`client.id`). |

**Ce que vous devez observer** : un lag faible (0, 1 ou 2), qui ne grandit pas. Le consumer suit le rythme du producer. Le lag n'est jamais exactement nul en permanence, car le commit automatique n'a lieu que toutes les 5 secondes.

### Étape 3 — Partager les partitions entre plusieurs consumers

Dans le **terminal B**, lancez un deuxième consumer, **dans le même groupe** :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-groupes --group facturation \
  --formatter-property print.partition=true --formatter-property print.key=true
```

**Ce que vous devez observer** : après une courte pause (le **rééquilibrage**), les partitions se répartissent. Par exemple, le terminal A n'affiche plus que les partitions 0 et 1, et le terminal B la partition 2.

Décrivez les **membres** du groupe :

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group facturation --members --verbose
```

- `--members` : une ligne par membre du groupe, au lieu d'une ligne par partition.
- `--verbose` : ajoute la colonne `ASSIGNMENT`, avec les partitions attribuées à chaque membre.

**Exemple de résultat** :

```
GROUP        CONSUMER-ID              HOST        CLIENT-ID         #PARTITIONS  ASSIGNMENT
facturation  console-consumer-6b0e... /127.0.0.1  console-consumer  2            commandes-groupes(0,1)
facturation  console-consumer-91fa... /127.0.0.1  console-consumer  1            commandes-groupes(2)
```

Lancez un **troisième** consumer dans le **terminal C** (même commande), puis un **quatrième** dans le **terminal D**. Après chaque lancement, observez les terminaux et relancez la description des membres.

**Ce que vous devez observer** :

| Consumers dans le groupe | Répartition |
| --- | --- |
| 1 | 3 partitions pour A |
| 2 | 2 partitions pour l'un, 1 pour l'autre |
| 3 | 1 partition chacun |
| 4 | 1 partition pour trois d'entre eux ; **le 4e a `#PARTITIONS 0`** et n'affiche rien |

> **Le point essentiel** : à aucun moment deux consumers du même groupe ne lisent la même partition. Dans `--describe --group facturation`, chaque partition a **un seul** `CONSUMER-ID`. C'est ce qui garantit qu'un message n'est traité qu'une fois par groupe, et dans l'ordre de sa partition. Le 4e consumer est inutile pour le débit, mais il sert de **remplaçant** : il prendra le relais si un autre tombe.

**Faites tomber un consumer** : dans le terminal A, tapez `Ctrl+C`.

**Ce que vous devez observer** : après un rééquilibrage, la partition de A est reprise par un autre membre, souvent le remplaçant D. Les messages continuent d'arriver, sans trou : le nouveau lecteur reprend à l'offset validé par A.

> En quittant avec `Ctrl+C`, le consumer prévient le groupe, et le rééquilibrage est immédiat. Si le programme est tué brutalement (`kill -9`, panne de la machine), le coordinateur ne le détecte qu'après `session.timeout.ms` (45 secondes par défaut) sans nouvelles de sa part. Pendant ce temps, ses partitions ne sont pas lues.

Gardez les consumers B, C et D ouverts pour l'étape suivante.

### Étape 4 — Plusieurs groupes indépendants

Dans le **terminal E**, lancez un consumer d'un **autre groupe**, `analytique`, depuis le début du topic :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-groupes --group analytique --from-beginning \
  --formatter-property print.partition=true --formatter-property print.offset=true
```

**Ce que vous devez observer** :

- Le terminal E affiche **tous** les messages depuis le premier (`Offset:0`), des 3 partitions, puis suit le flux en direct.
- Les consumers de `facturation` (B, C, D) ne sont pas perturbés : pas de rééquilibrage chez eux.

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group analytique
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group facturation
```

**Ce que vous devez observer** : chaque groupe a **ses propres** `CURRENT-OFFSET`. Un message lu par `facturation` reste disponible pour `analytique`, et inversement : c'est le modèle **publication / abonnement**.

> **À retenir** : un groupe = une application. Dans un groupe, les partitions sont partagées (modèle de la **file d'attente**) ; entre groupes, chacun reçoit tout (modèle **publication / abonnement**).

Arrêtez maintenant **tous les consumers** (B, C, D, E) avec `Ctrl+C`. Laissez le producer du terminal P tourner.

### Étape 5 — Offset validé, lag et reprise

Les consumers de `facturation` sont tous arrêtés, mais le producer continue d'écrire. Décrivez le groupe deux fois, à 20 secondes d'intervalle :

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group facturation
sleep 20
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group facturation
```

**Ce que vous devez observer** :

- un message indique que le groupe n'a **aucun membre actif** ;
- `CURRENT-OFFSET` ne bouge plus : c'est la dernière position validée avant l'arrêt ;
- `LOG-END-OFFSET` augmente, et le `LAG` avec lui : une quarantaine de messages en 20 secondes.

Relancez **un** consumer de `facturation`, en ajoutant cette fois `--from-beginning` et l'affichage de l'offset :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-groupes --group facturation --from-beginning \
  --formatter-property print.partition=true --formatter-property print.offset=true
```

**Ce que vous devez observer** : le consumer **ne repart pas du début**. Il affiche d'abord, très vite, les messages accumulés pendant son absence, puis suit le flux en direct. Il a repris à l'offset validé, et le lag retombe près de zéro.

> **Le piège classique** : `--from-beginning` règle `auto.offset.reset=earliest`, qui ne s'applique **que si le groupe n'a aucun offset validé**. Pour un groupe qui a déjà lu, il est sans effet. Pour relire depuis le début, il faut **réinitialiser** les offsets du groupe : c'est l'étape 6.

Arrêtez ce consumer avec `Ctrl+C`.

### Étape 6 — Réinitialiser les offsets d'un groupe

On veut que `facturation` relise tout, par exemple après la correction d'un bug de traitement.

**D'abord, simulez** la réinitialisation avec `--dry-run` :

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --group facturation --topic commandes-groupes \
  --reset-offsets --to-earliest --dry-run
```

| Option | Rôle |
| --- | --- |
| `--reset-offsets` | Modifier les offsets validés du groupe. |
| `--topic commandes-groupes` | Sur ce topic ; `--all-topics` pour tous les topics du groupe. |
| `--to-earliest` | Vers le premier message encore présent. |
| `--dry-run` | **Afficher** les nouveaux offsets sans rien modifier. |

**Ce que vous devez voir** : un tableau `NEW-OFFSET` avec 0 pour chaque partition. Rien n'a encore changé.

**Appliquez** avec `--execute` :

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --group facturation --topic commandes-groupes \
  --reset-offsets --to-earliest --execute
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group facturation
```

**Ce que vous devez voir** : `CURRENT-OFFSET` à 0 et un `LAG` égal au nombre total de messages.

Les autres cibles possibles :

| Option | Effet |
| --- | --- |
| `--to-latest` | Aller à la fin : ignorer tous les messages en attente. |
| `--to-offset 10` | Aller à l'offset 10 de chaque partition. |
| `--shift-by -5` | Reculer de 5 messages (ou avancer avec un nombre positif). |
| `--to-datetime 2026-12-18T09:00:00.000` | Aller au premier message écrit après cette date et cette heure. |

Essayez `--shift-by -5 --execute`, puis décrivez le groupe.

**Provoquez l'erreur classique** : lancez un consumer de `facturation` dans le terminal A, puis, pendant qu'il tourne, relancez la réinitialisation :

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --group facturation --topic commandes-groupes \
  --reset-offsets --to-earliest --execute
```

**Ce que vous devez voir** : une erreur indiquant que les offsets ne peuvent être réinitialisés que si le groupe est **inactif**, et que son état actuel est `Stable`. Un consumer actif écraserait aussitôt les nouveaux offsets avec ses propres commits. Arrêtez le consumer du terminal A, puis relancez la commande : elle réussit.

Relancez enfin un consumer de `facturation` : il relit tout le topic depuis le début.

### Étape 7 — Commit automatique ou absent : la preuve par la relecture

Le consumer console valide ses offsets automatiquement (toutes les 5 secondes, et à l'arrêt). Désactivons ce commit :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-groupes --group sans-commit --from-beginning \
  --command-property enable.auto.commit=false --max-messages 10 \
  --formatter-property print.partition=true --formatter-property print.offset=true
```

- `--command-property enable.auto.commit=false` : le consumer ne valide jamais ses offsets.
- `--max-messages 10` : lire 10 messages, puis s'arrêter.

Notez les 10 messages affichés, puis relancez **exactement la même commande**.

**Ce que vous devez observer** : les **mêmes 10 messages** s'affichent à nouveau. Sans commit, le groupe `sans-commit` n'a enregistré aucune position : à chaque lancement, il repart du début.

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group sans-commit
```

**Ce que vous devez voir** : aucun offset validé. Selon la version, la commande affiche des colonnes vides (`-`), ou indique que le groupe n'existe pas, puisqu'il n'a ni membre ni offset.

Relancez maintenant **sans** `--command-property enable.auto.commit=false`, deux fois de suite : la seconde exécution affiche les 10 messages **suivants**. Le commit a été fait à l'arrêt du premier.

> **À retenir** : la position d'un consumer n'existe qu'en mémoire ; seul le **commit** la rend durable. Le commit automatique est simple, mais il valide sur une horloge, sans savoir si votre traitement a réussi. Pour un traitement important, on valide **soi-même, après le traitement** : c'est la partie B.

### Étape 8 — Le nouveau protocole de groupe (KIP-848)

Kafka 4.0 a rendu disponible en production un **nouveau protocole de groupe** (`group.protocol=consumer`). Les différences avec le protocole `classic` :

| | Protocole `classic` | Protocole `consumer` (KIP-848) |
| --- | --- | --- |
| Qui calcule la répartition ? | Un des consumers, élu chef du groupe | Le **coordinateur**, côté broker |
| Pendant un rééquilibrage | Souvent, **tous** les membres s'arrêtent et rendent leurs partitions | Seules les partitions **déplacées** sont interrompues ; les autres continuent |
| Réglages côté client | `partition.assignment.strategy`, `session.timeout.ms`, `heartbeat.interval.ms` | Ces réglages sont **interdits** côté client ; ils se règlent sur le broker |
| Statut | Protocole historique ; Kafka 4.3 recommande de le quitter | Disponible depuis Kafka 4.0 |

Lancez deux consumers dans un nouveau groupe, `facturation-v2`, avec le nouveau protocole (terminaux A et B) :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-groupes --group facturation-v2 \
  --command-property group.protocol=consumer --formatter-property print.partition=true
```

Décrivez l'état des deux groupes :

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group facturation --state
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group facturation-v2 --state
```

**Ce que vous devez observer** : l'état (`STATE`), le coordinateur (`COORDINATOR`) et la stratégie de répartition (`ASSIGNMENT-STRATEGY`). Pour `facturation-v2`, la stratégie est un algorithme du broker (par exemple `uniform`), et des colonnes propres au nouveau protocole peuvent apparaître, comme l'époque du groupe (`GROUP-EPOCH`).

Ajoutez et retirez des consumers dans `facturation-v2` comme à l'étape 3 : la règle « une partition, un seul consumer du groupe » est identique. La différence, une interruption plus courte des autres membres, se voit mieux dans le code : c'est l'objet de la partie B.

**Faites le test des réglages interdits** :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-groupes --group facturation-v2 \
  --command-property group.protocol=consumer --command-property session.timeout.ms=10000
```

**Ce que vous devez voir** : une erreur de configuration. Avec le nouveau protocole, `session.timeout.ms` se règle sur le broker (`group.consumer.session.timeout.ms`).

Arrêtez tous les consumers, puis **arrêtez le producer** du terminal P (`Ctrl+C`).

### Récapitulatif des commandes natives

| Besoin | Commande |
| --- | --- |
| Lire dans un groupe | `kafka-console-consumer.sh --topic <t> --group <g>` |
| Afficher partition, offset, clé | `--formatter-property print.partition=true` (`print.offset`, `print.key`) |
| Lister les groupes | `kafka-consumer-groups.sh --list` |
| Offsets et lag d'un groupe | `kafka-consumer-groups.sh --describe --group <g>` |
| Membres et partitions attribuées | `kafka-consumer-groups.sh --describe --group <g> --members --verbose` |
| État, coordinateur, stratégie | `kafka-consumer-groups.sh --describe --group <g> --state` |
| Simuler / appliquer une réinitialisation | `kafka-consumer-groups.sh --group <g> --topic <t> --reset-offsets --to-earliest --dry-run` / `--execute` |
| Désactiver le commit automatique | `--command-property enable.auto.commit=false` |
| Nouveau protocole de groupe | `--command-property group.protocol=consumer` |
| Supprimer un groupe inactif | `kafka-consumer-groups.sh --delete --group <g>` |

Toutes ces commandes prennent l'option `--bootstrap-server $BS`.

---

## Partie B — Code Java

Le code rend visibles deux choses que la console cache : le **rééquilibrage**, vu de l'intérieur d'un consumer, et le **commit manuel**, avec ce qui se passe quand le programme plante entre le traitement et le commit.

### B.1 Le module de l'atelier

```bash
cd ~/kafka-ateliers/KAFKA_JAVA
mvn -q -pl atelier-04-consumers compile
```

| Fichier | Rôle |
| --- | --- |
| `ConsumerGroupe.java` | Un membre de groupe qui affiche les partitions reçues et rendues à chaque rééquilibrage. |
| `ConsumerCommitManuel.java` | Un consumer qui valide ses offsets lui-même, après traitement, et peut simuler un plantage. |
| `InspecterGroupe.java` | L'équivalent de `kafka-consumer-groups.sh --describe` en code : état, membres, offsets, lag. |

Relancez le producer continu dans le terminal P : `./scripts/produire_en_continu.sh` (depuis le dossier `atelier-04-consumers`).

### B.2 Voir le rééquilibrage de l'intérieur : `ConsumerGroupe.java`

```java
props.put(ConsumerConfig.GROUP_ID_CONFIG, groupe);
props.put(ConsumerConfig.GROUP_PROTOCOL_CONFIG, protocole);   // "classic" ou "consumer"

consumer.subscribe(List.of(TOPIC), new ConsumerRebalanceListener() {
    public void onPartitionsAssigned(Collection<TopicPartition> p) { /* partitions reçues */ }
    public void onPartitionsRevoked(Collection<TopicPartition> p)  { /* partitions rendues */ }
});

while (true) {
    for (ConsumerRecord<String, String> m : consumer.poll(Duration.ofMillis(500))) { ... }
}
```

| Notion | Explication |
| --- | --- |
| `subscribe` | S'abonner à un topic **en tant que membre du groupe** : c'est le groupe qui décide des partitions lues (contrairement à `assign`, vu à l'atelier 2). |
| `ConsumerRebalanceListener` | Un objet prévenu à chaque rééquilibrage : `onPartitionsRevoked` avant de rendre des partitions, `onPartitionsAssigned` après en avoir reçu. On y valide des offsets, on y vide un cache… |
| `poll()` en boucle | Le cœur du consumer. Chaque appel ramène des messages **et** maintient le consumer en vie dans le groupe. Si le traitement entre deux `poll()` dépasse `max.poll.interval.ms` (5 minutes), le consumer est exclu du groupe. |
| `wakeup()` | La seule méthode du consumer qu'on peut appeler depuis un autre fil d'exécution. Elle fait sortir `poll()` avec une `WakeupException` : c'est la façon propre d'arrêter la boucle sur `Ctrl+C`. |
| `close()` | Valide les derniers offsets (commit automatique) et quitte le groupe : le rééquilibrage est immédiat. |

**Le scénario, avec le protocole `classic`** (terminaux A, B, C) :

```bash
mvn -q -pl atelier-04-consumers exec:java -Dexec.args="atelier4-classic classic"
```

1. Lancez-le dans le terminal A. **Ce que vous devez voir** : `>>> consumer-1234 reçoit les partitions : [0, 1, 2]`, puis les messages.
2. Lancez-le dans le terminal B. **Ce que vous devez voir** dans A : `<<< ... rend les partitions : [0, 1, 2]`, puis `>>> ... reçoit les partitions : [0, 1]`. Le consumer A a rendu **toutes** ses partitions, même celles qu'il garde : avec la stratégie par défaut, le rééquilibrage du protocole `classic` arrête tout le groupe un court instant.
3. Lancez-le dans le terminal C, puis arrêtez A avec `Ctrl+C` : observez les messages `rend` et `reçoit` dans B et C.

**Le même scénario, avec le nouveau protocole** :

```bash
mvn -q -pl atelier-04-consumers exec:java -Dexec.args="atelier4-v2 consumer"
```

**Ce que vous devez observer** : quand B arrive, A ne rend **que** la partition qui part chez B (par exemple `rend [2]`) et continue de lire les autres sans interruption. Le rééquilibrage est **incrémental**.

Pendant les deux scénarios, comparez avec la vue de la ligne de commande :

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group atelier4-classic --members --verbose
```

Arrêtez tous les consumers avec `Ctrl+C`.

### B.3 Commit manuel et plantage : `ConsumerCommitManuel.java`

```java
props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");   // pas de commit automatique
props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, "5");         // au plus 5 messages par poll

ConsumerRecords<String, String> lot = consumer.poll(Duration.ofMillis(1000));
for (ConsumerRecord<String, String> m : lot) {
    traiter(m);
}
consumer.commitSync();    // valider APRÈS le traitement : "au moins une fois"
```

| Notion | Explication |
| --- | --- |
| `enable.auto.commit=false` | Le consumer ne valide plus rien de lui-même. |
| `max.poll.records` | Le nombre maximal de messages rendus par un `poll()` (500 par défaut). Réduit à 5 pour suivre le déroulé. |
| `commitSync()` | Valide, pour chaque partition, l'offset **qui suit** le dernier message rendu par `poll()`, et attend la confirmation du broker. `commitAsync()` n'attend pas : plus rapide, mais sans garantie que le commit a réussi. |
| `consumer.committed(...)` | Lit les offsets validés du groupe. Le programme les affiche à chaque attribution de partitions : c'est le point de reprise. |
| `Runtime.halt(1)` | Arrête la JVM **immédiatement**, sans exécuter les blocs `finally` ni fermer le consumer : c'est notre panne simulée. |

**Le scénario du doublon** :

1. Lancez le programme avec un plantage simulé après 7 messages :
   ```bash
   mvn -q -pl atelier-04-consumers exec:java \
       -Dexec.mainClass=fr.formation.kafka.atelier04.ConsumerCommitManuel -Dexec.args="7"
   ```
   **Ce que vous devez voir** : les offsets validés (aucun au premier lancement), un lot de 5 messages traités et validés (`commit effectué`), 2 messages traités, puis `PLANTAGE SIMULÉ`.
2. Notez les offsets des 2 derniers messages traités, puis relancez **sans** plantage :
   ```bash
   mvn -q -pl atelier-04-consumers exec:java \
       -Dexec.mainClass=fr.formation.kafka.atelier04.ConsumerCommitManuel
   ```
   **Ce que vous devez observer** : la lecture reprend à l'offset validé, et les **2 messages traités juste avant le plantage sont traités une seconde fois**. Ils avaient été traités, mais pas validés. Aucun message n'est perdu, mais il y a des doublons : c'est la sémantique **« au moins une fois »**.

**À vous** : déplacez `consumer.commitSync()` **avant** la boucle de traitement (juste après le `poll()`), puis rejouez le scénario. Les 2 messages ne sont plus retraités, mais ils n'ont jamais été réellement traités : ils sont **perdus**. C'est la sémantique **« au plus une fois »**. Remettez le commit à sa place.

### B.4 Inspecter un groupe par le code : `InspecterGroupe.java`

```java
ConsumerGroupDescription d = admin.describeConsumerGroups(List.of(groupe)).all().get().get(groupe);
d.groupState(); d.type(); d.members();                      // état, protocole, membres

Map<TopicPartition, OffsetAndMetadata> valides =
        admin.listConsumerGroupOffsets(groupe).partitionsToOffsetAndMetadata().get();
Map<TopicPartition, ListOffsetsResultInfo> fins = admin.listOffsets(demande).all().get();
long lag = fins.get(tp).offset() - valides.get(tp).offset();
```

| Notion | Explication |
| --- | --- |
| `describeConsumerGroups` | État du groupe (`STABLE`, `EMPTY`…), type de protocole (`CLASSIC` ou `CONSUMER`), coordinateur et membres avec leurs partitions. |
| `listConsumerGroupOffsets` | Les offsets validés du groupe, lus dans `__consumer_offsets`. |
| `listOffsets` + `OffsetSpec.latest()` | Les offsets de fin des partitions. |
| Lag | Leur différence : ce que l'outil de supervision de l'atelier 9 calcule en continu. |

```bash
mvn -q -pl atelier-04-consumers exec:java \
    -Dexec.mainClass=fr.formation.kafka.atelier04.InspecterGroupe -Dexec.args="facturation"
```

**Exemple de résultat** :

```
Groupe facturation | état : EMPTY | protocole : CLASSIC | coordinateur : nœud 2
Membres : 0

TOPIC                PARTITION OFFSET VALIDÉ   OFFSET DE FIN   LAG
commandes-groupes    0         152             187             35
commandes-groupes    1         140             171             31
commandes-groupes    2         161             199             38
Lag total : 104 message(s)
```

Comparez avec `kafka-consumer-groups.sh --describe --group facturation` : les chiffres doivent être identiques. Relancez avec `atelier4-v2` pendant que des consumers tournent : l'état passe à `STABLE` et le protocole à `CONSUMER`.

### B.5 Exercices

1. Dans `ConsumerGroupe`, ajoutez `props.put(ConsumerConfig.PARTITION_ASSIGNMENT_STRATEGY_CONFIG, "org.apache.kafka.clients.consumer.CooperativeStickyAssignor")` et rejouez le scénario `classic` de B.2. Le rééquilibrage devient-il incrémental ? Essayez ensuite ce réglage avec le protocole `consumer` : que se passe-t-il ?
2. Dans `ConsumerCommitManuel`, remplacez `commitSync()` par `commitAsync()` avec un callback qui affiche les erreurs de commit. Quand ce choix est-il raisonnable ?
3. Dans `ConsumerGroupe`, ajoutez un `Thread.sleep(400)` après chaque message pour simuler un traitement lent. Lancez 2 consumers, puis observez le lag avec `InspecterGroupe`. Ajoutez un 3e consumer : le lag diminue-t-il ? Et un 4e ?
4. Faites évoluer `InspecterGroupe` pour qu'il s'affiche toutes les 5 secondes, en boucle : vous avez écrit un mini-outil de supervision du lag.

---

## Erreurs fréquentes

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| Le consumer n'affiche rien au démarrage | Groupe nouveau et `auto.offset.reset=latest` : il attend les nouveaux messages. | Vérifiez que le producer tourne, ou utilisez `--from-beginning` pour un groupe sans offset. |
| `--from-beginning` ne relit pas depuis le début | Le groupe a déjà des offsets validés : `auto.offset.reset` ne s'applique pas. | Réinitialisez les offsets (`--reset-offsets --to-earliest --execute`), ou utilisez un nouveau groupe. |
| Erreur à la réinitialisation : le groupe doit être inactif | Un consumer du groupe tourne encore. | Arrêtez tous les membres du groupe, vérifiez avec `--describe --members`, puis relancez. |
| Un consumer ne reçoit aucune partition | Plus de consumers que de partitions dans le groupe. | Comportement normal : il sert de remplaçant. Pour plus de parallélisme, ajoutez des partitions au topic. |
| Les partitions d'un consumer arrêté ne sont reprises qu'au bout de 45 secondes | Il a été tué sans quitter le groupe (`kill -9`, panne). | Arrêtez toujours proprement (`Ctrl+C`, `close()`). |
| Rééquilibrages à répétition, lag qui grandit | Traitement trop long entre deux `poll()` : le consumer dépasse `max.poll.interval.ms` et il est exclu. | Accélérez le traitement, réduisez le lot (`max.poll.records` en Java), ou augmentez `max.poll.interval.ms`. |
| Des messages sont traités deux fois après un redémarrage | Commit après traitement et plantage entre les deux : « au moins une fois ». | Comportement attendu : rendez le traitement idempotent (clé unique, mise à jour plutôt qu'ajout). |
| Des messages semblent perdus après un plantage | Commit avant la fin du traitement (commit automatique avec traitement asynchrone, ou commit placé trop tôt). | Validez après le traitement, avec un commit manuel. |
| Erreur de configuration avec `group.protocol=consumer` | `session.timeout.ms`, `heartbeat.interval.ms` ou `partition.assignment.strategy` réglés côté client. | Retirez ces réglages : avec le nouveau protocole, ils se règlent sur le broker. |
| `kafka-consumer-groups.sh --describe` indique que le groupe n'existe pas | Groupe sans membre et sans offset validé, ou faute de frappe dans le nom. | Vérifiez avec `--list`. |

---

## Résumé

- Un **consumer group** est l'ensemble des consumers qui partagent un `group.id`. Chaque partition est lue par **un seul** membre du groupe ; un membre en trop reste **inactif** et sert de remplaçant.
- Le **parallélisme maximal** d'un groupe est le **nombre de partitions**.
- Des **groupes différents** lisent le même topic **indépendamment**, chacun avec ses offsets : file d'attente dans un groupe, publication / abonnement entre groupes.
- L'**offset validé** est enregistré dans `__consumer_offsets` ; c'est le point de reprise après un redémarrage ou un rééquilibrage. Le **lag** = offset de fin − offset validé.
- `auto.offset.reset` ne s'applique **que** si le groupe n'a aucun offset validé. Pour relire, on **réinitialise** les offsets d'un groupe **inactif** avec `kafka-consumer-groups.sh --reset-offsets`.
- **Commit après traitement** = « au moins une fois » (doublons possibles) ; **commit avant traitement** = « au plus une fois » (pertes possibles).
- Le **nouveau protocole** (`group.protocol=consumer`, Kafka 4.0) calcule la répartition sur le broker et rend les rééquilibrages incrémentaux.

## Questions de vérification

1. Un topic a 6 partitions ; un groupe compte 4 consumers. Combien de partitions chaque consumer lit-il ? Et avec 8 consumers ?
2. Deux applications, facturation et analytique, doivent toutes les deux recevoir toutes les commandes. Faut-il un groupe ou deux ? Pourquoi ?
3. Un groupe a lu jusqu'à l'offset 120 et s'est arrêté ; la partition contient maintenant 200 messages. Quel est le lag ? Où reprendra la lecture, avec ou sans `--from-beginning` ?
4. Un consumer traite un message, puis plante avant de valider son offset. Que se passe-t-il au redémarrage ? Quelle sémantique est-ce ?
5. Pourquoi Kafka refuse-t-il de réinitialiser les offsets d'un groupe actif ?

<details>
<summary>Réponses</summary>

1. Avec 4 consumers : 2 consumers lisent 2 partitions et 2 en lisent 1 (6 = 2 + 2 + 1 + 1). Avec 8 : 6 consumers lisent une partition chacun, 2 restent inactifs.
2. Deux groupes : chaque groupe reçoit tous les messages. Dans un seul groupe, les partitions seraient partagées et chaque application ne verrait qu'une partie des commandes.
3. Le lag est de 80 (200 − 120). La lecture reprend à l'offset 120 dans les deux cas : `--from-beginning` ne s'applique qu'à un groupe sans offset validé.
4. Le message est relu et traité une seconde fois : « au moins une fois », avec un doublon.
5. Un consumer actif continue de valider sa propre position : il écraserait aussitôt les offsets réinitialisés.

</details>

## Bonus

### Bonus 1 — Lire les offsets dans `__consumer_offsets`

Les offsets validés sont de simples messages du topic interne `__consumer_offsets`. Un formateur spécial du consumer console les rend lisibles :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic __consumer_offsets --from-beginning \
  --formatter org.apache.kafka.tools.consumer.OffsetsMessageFormatter --max-messages 20
```

**Ce que vous devez voir** : des lignes de la forme `[facturation,commandes-groupes,0]::OffsetAndMetadata(offset=152, ...)`, soit un commit par ligne. Si la classe du formateur n'est pas trouvée, la version de Kafka la range ailleurs : cherchez-la avec `ls ~/kafka/libs | grep tools`. Ne modifiez jamais ce topic.

### Bonus 2 — L'appartenance statique

Chaque redémarrage d'un consumer, par exemple lors d'un déploiement, déclenche deux rééquilibrages : un au départ, un au retour. Avec l'**appartenance statique**, le groupe reconnaît le consumer à son retour et lui rend ses partitions sans rééquilibrage, tant qu'il revient avant `session.timeout.ms` :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-groupes --group statique \
  --command-property group.instance.id=instance-A --formatter-property print.partition=true
```

Lancez deux consumers avec des `group.instance.id` différents (`instance-A`, `instance-B`), arrêtez A, relancez-le en moins de 45 secondes, et observez avec `--describe --members` qu'aucune partition n'a changé de main.

### Bonus 3 — Pour le projet Vélib

Le TP « Créer votre première application Kafka » lance deux consumers `velib-monitor-stations` sur un topic de 10 partitions. Avec ce que vous savez maintenant :

- Combien de consumers au maximum sont utiles dans ce groupe ?
- Si l'on ajoute un consumer d'alertes « station vide », doit-il être dans le même groupe que le consumer de suivi, ou dans un autre ?
- Le consumer de suivi garde en mémoire le dernier état de chaque station. Que se passe-t-il pour cet état quand un rééquilibrage lui retire une partition ? Quel callback utiliser pour le gérer ?

---

*Atelier suivant : **Atelier 5 — Kafka Connect et PostgreSQL en temps réel**.*

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur.*
