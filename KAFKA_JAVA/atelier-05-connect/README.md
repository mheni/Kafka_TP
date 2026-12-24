# Atelier 5 — Kafka Connect et PostgreSQL en temps réel

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](../LICENCE.md)).

| Durée | Niveau | Chapitre du cours | Version Java |
| --- | --- | --- | --- |
| 3 h (2 h de commandes + 1 h de code) | Intermédiaire | Chapitre 6 : Kafka Connect, connecteurs source et sink, CDC avec Debezium, DLQ | Java 17 · kafka-clients 4.4.0 · JDBC PostgreSQL |

## Objectifs

À la fin de cet atelier, vous saurez :

1. Installer **PostgreSQL** sur Ubuntu, créer une base, une table et des **utilisateurs** aux droits limités.
2. Activer la **réplication logique** de PostgreSQL, indispensable à la capture des changements.
3. Installer et démarrer **Kafka Connect** en mode distribué, et le piloter par son **API REST**.
4. Créer un **connecteur source** qui envoie dans Kafka, **en temps réel**, chaque ligne insérée, modifiée ou supprimée dans une table (**CDC** avec Debezium).
5. Créer un **connecteur sink** qui écrit un topic hors de Kafka, avec une **file d'erreurs** (*dead letter queue*).
6. Transformer les messages au passage avec une **SMT** (*Single Message Transform*).
7. Exploiter les événements de changement dans une application Java.

## Prérequis

- **Ateliers 1 à 4 terminés.** Le cluster de 3 nœuds est démarré :

  ```bash
  cd ~/kafka-ateliers/KAFKA_JAVA/atelier-01-installation
  ./scripts/05_demarrer_cluster.sh
  ```

- 2 Go de mémoire libres en plus du cluster (pour PostgreSQL et Kafka Connect), un accès Internet et les droits `sudo`.
- Dans chaque terminal :

  ```bash
  export BS=localhost:9092,localhost:9192,localhost:9292
  cd ~/kafka-ateliers/KAFKA_JAVA/atelier-05-connect
  ```

**Contenu du dossier de l'atelier** :

| Dossier | Contenu |
| --- | --- |
| [`scripts/`](scripts/) | Installation de PostgreSQL, création de la base, installation des plugins, démarrage et arrêt de Kafka Connect, nettoyage. |
| [`sql/`](sql/) | Le script SQL qui crée les utilisateurs, la base, la table et la publication. |
| [`config/`](config/) | Le modèle de configuration du worker Kafka Connect. |
| [`connecteurs/`](connecteurs/) | La configuration JSON de chaque connecteur. |

> **Option Docker** : PostgreSQL peut tourner dans un conteneur (voir la section [Option Docker](#option-docker)). Kafka Connect reste installé normalement, comme le cluster.

## Déroulé

| Partie | Contenu | Durée |
| --- | --- | --- |
| Notions | Kafka Connect, CDC, réplication logique | 15 min |
| Partie A | Commandes natives, en 10 étapes | 1 h 45 |
| Partie B | Code Java : une application qui écrit en base, un consumer des événements Debezium, l'API REST de Connect | 1 h |
| Fin | Erreurs fréquentes, résumé, questions, bonus | — |

---

## Les notions à connaître

### Kafka Connect

| Notion | Explication |
| --- | --- |
| **Kafka Connect** | Un outil fourni avec Kafka pour **déplacer des données** entre Kafka et d'autres systèmes (bases, fichiers, moteurs de recherche…) **sans écrire de code** : on choisit un connecteur, on le configure en JSON, Connect fait le reste. |
| **Worker** | Un processus Java qui exécute les connecteurs. En mode **distribué**, plusieurs workers qui partagent le même `group.id` forment un cluster Connect et se répartissent le travail. |
| **Connecteur source** | Lit un système externe et **écrit dans Kafka** (base de données → topic). |
| **Connecteur sink** | Lit Kafka et **écrit dans un système externe** (topic → fichier, base, Elasticsearch…). |
| **Tâche** (*task*) | Une unité de travail d'un connecteur. `tasks.max` en fixe le maximum ; un connecteur PostgreSQL CDC n'en utilise qu'une. |
| **Plugin** | Le fichier `.jar` (ou le dossier) qui contient un connecteur. Connect les cherche dans `plugin.path`. Les connecteurs ne sont **pas** inclus dans Kafka, sauf les connecteurs « fichier » de démonstration. |
| **Convertisseur** (*converter*) | Transforme les données entre le format interne de Connect et les octets écrits dans Kafka : JSON, Avro (atelier 6), texte brut… |
| **SMT** (*Single Message Transform*) | Une transformation légère appliquée à chaque message au passage : renommer un champ, filtrer, aplatir… |
| **Topics internes** | `connect-configs`, `connect-offsets`, `connect-status` : les workers y rangent la configuration des connecteurs, leur progression et leur état. Ils sont créés automatiquement au premier démarrage. |
| **API REST** | L'interface d'administration de Connect (port 8083) : créer, lister, configurer, mettre en pause, redémarrer, supprimer des connecteurs. |
| **DLQ** (*dead letter queue*) | Un topic où un connecteur sink range les messages qu'il n'arrive pas à traiter, au lieu de s'arrêter. |

### La capture des changements (CDC)

| Notion | Explication |
| --- | --- |
| **CDC** (*Change Data Capture*) | Capter **chaque changement** d'une base de données (insertion, modification, suppression) au moment où il se produit, et le publier sous forme d'événement. |
| **WAL** (*Write-Ahead Log*) | Le journal où PostgreSQL écrit chaque modification **avant** de l'appliquer. C'est la source de vérité de la base. |
| **Réplication logique** | Un mécanisme de PostgreSQL qui traduit le WAL en changements lisibles, ligne par ligne. Il faut l'activer : `wal_level=logical`. |
| **Publication** | La liste des tables dont PostgreSQL diffuse les changements. |
| **Slot de réplication** | Un « marque-page » dans le WAL pour un lecteur donné. PostgreSQL garde le WAL tant que le lecteur ne l'a pas lu : **aucun changement n'est perdu**, même si Kafka Connect est arrêté. Revers : un slot abandonné fait grossir le WAL indéfiniment. |
| **`pgoutput`** | Le module de PostgreSQL (version 10 et plus) qui produit les changements de la réplication logique. Rien à installer. |
| **Debezium** | Un projet open source de connecteurs CDC pour Kafka Connect (PostgreSQL, MySQL, SQL Server, Oracle, MongoDB…). |
| **Snapshot** | La copie initiale : au premier démarrage, Debezium lit toutes les lignes existantes, puis suit les nouveaux changements. |

**Pourquoi le CDC plutôt qu'une requête régulière ?** Un connecteur qui interroge la table toutes les 5 secondes (`SELECT ... WHERE id > dernier_id`) charge la base, rate les **suppressions**, ne voit que l'état final si une ligne change deux fois entre deux passages, et ajoute un délai. Le CDC lit le journal : tous les changements, dans l'ordre, en quelques millisecondes, presque sans charge pour la base.

**L'architecture de l'atelier** :

```
                                                 Kafka Connect (worker, port 8083)
  Application ──INSERT/UPDATE/DELETE──► PostgreSQL ──WAL──► [Debezium postgres-cdc] ──► topic boutique.public.commandes
  (boutique_app)                        base boutique        (utilisateur debezium)            │
                                        table commandes                                         ├──► [archive-commandes] ──► fichier
                                                                                                └──► votre application Java
```

---

## Partie A — Commandes natives

### Étape 1 — Installer PostgreSQL et activer la réplication logique

```bash
# Installer PostgreSQL (le serveur, le client psql et des extensions courantes)
sudo apt update
sudo apt install -y postgresql postgresql-contrib curl jq

# Vérifier que le service tourne
sudo systemctl status postgresql --no-pager
```

- Ubuntu 24.04 installe PostgreSQL 16 ; Ubuntu 22.04, PostgreSQL 14. Les deux conviennent.
- Le service démarre tout seul et redémarrera avec la machine.
- `curl` envoie des requêtes HTTP (pour l'API REST de Kafka Connect) et `jq` met en forme les réponses JSON.

PostgreSQL crée un compte système `postgres`, qui est aussi le **superutilisateur** de la base. Pour lancer une commande en son nom :

```bash
sudo -u postgres psql -c "SELECT version();"
```

- `sudo -u postgres` exécute la commande en tant qu'utilisateur système `postgres`.
- `psql` est le client en ligne de commande de PostgreSQL ; `-c` exécute une requête et quitte.

**Activez la réplication logique.** Par défaut, PostgreSQL écrit dans son journal (WAL) juste ce qu'il faut pour se réparer après une panne (`wal_level=replica`). Pour que Debezium puisse y lire chaque changement de ligne, il faut le niveau `logical` :

```bash
sudo -u postgres psql -c "SHOW wal_level;"
sudo -u postgres psql -c "ALTER SYSTEM SET wal_level = logical;"
sudo systemctl restart postgresql
sudo -u postgres psql -c "SHOW wal_level;"
```

- `ALTER SYSTEM SET` enregistre le réglage dans le fichier `postgresql.auto.conf`, sans avoir à chercher le fichier de configuration.
- Ce réglage ne s'applique qu'au **redémarrage** du serveur.

**Ce que vous devez voir** : `replica` avant, `logical` après le redémarrage.

> Script équivalent : `./scripts/01_installer_postgresql.sh`

### Étape 2 — Créer les utilisateurs, la base et la table

Ouvrez le script SQL et lisez-le :

```bash
cat sql/01_creer_base.sql
```

Il crée, dans l'ordre :

| Objet | Rôle |
| --- | --- |
| Utilisateur `boutique_app` (mot de passe `app_mdp`) | L'**application** : propriétaire de la base, il écrit les commandes. |
| Utilisateur `debezium` (mot de passe `dbz_mdp`), avec le droit `REPLICATION` | Le **connecteur** : il lit le journal des changements et les tables, sans pouvoir rien modifier. |
| Base `boutique` | Appartient à `boutique_app`. |
| Table `commandes` | `id`, `client`, `produit`, `montant`, `statut`, `cree_le`. |
| `REPLICA IDENTITY FULL` | PostgreSQL écrit dans le journal **toutes** les anciennes valeurs d'une ligne modifiée ou supprimée. Debezium pourra montrer l'avant et l'après. |
| `GRANT CONNECT / USAGE / SELECT` | Les droits de lecture de `debezium`, pour la copie initiale. |
| Publication `dbz_publication` | La liste des tables diffusées par la réplication logique : ici, `commandes`. |
| 3 commandes | Des données présentes **avant** le démarrage du connecteur. |

Une bonne pratique est appliquée ici : **un utilisateur par usage**, avec le minimum de droits. Le connecteur n'utilise jamais le compte de l'application, ni le superutilisateur.

Exécutez le script :

```bash
sudo -u postgres psql -v ON_ERROR_STOP=1 < sql/01_creer_base.sql
```

- `< fichier` : c'est **votre** shell qui lit le fichier et le transmet à `psql`. Avec `-f fichier`, ce serait l'utilisateur `postgres`, qui n'a souvent pas le droit de lire votre dossier personnel.
- `-v ON_ERROR_STOP=1` : arrêter à la première erreur.

**Ce que vous devez voir** : `CREATE ROLE` (deux fois), `CREATE DATABASE`, `CREATE TABLE`, `GRANT`, `CREATE PUBLICATION`, `INSERT 0 3`.

> Script équivalent : `./scripts/02_creer_base.sh`

**Connectez-vous avec l'utilisateur de l'application** :

```bash
export PSQL_APP="host=localhost dbname=boutique user=boutique_app password=app_mdp"
psql "$PSQL_APP"
```

`PSQL_APP` contient la **chaîne de connexion** : serveur, base, utilisateur, mot de passe. Vous êtes maintenant dans le client `psql` (invite `boutique=>`). Tapez :

```sql
\dt
SELECT * FROM commandes;
\q
```

- `\dt` liste les tables ; `\q` quitte `psql`. Les commandes qui commencent par `\` sont propres à `psql`.

**Ce que vous devez voir** : la table `commandes` et ses 3 lignes.

**Vérifiez les droits de `debezium`** :

```bash
export PSQL_DBZ="host=localhost dbname=boutique user=debezium password=dbz_mdp"
psql "$PSQL_DBZ" -c "SELECT count(*) FROM commandes;"
psql "$PSQL_DBZ" -c "INSERT INTO commandes (client, produit, montant) VALUES ('pirate', 'test', 1);"
```

**Ce que vous devez voir** : `3` pour la lecture, puis une erreur `permission denied for table commandes` pour l'écriture. C'est voulu.

### Étape 3 — Installer et démarrer Kafka Connect

#### 3.1 Installer les plugins

Kafka Connect est fourni avec Kafka (`connect-distributed.sh`), mais pas les connecteurs. On installe :

- le connecteur **Debezium pour PostgreSQL**, téléchargé depuis Maven Central, le dépôt officiel des bibliothèques Java ;
- les connecteurs **fichier**, fournis avec Kafka dans `libs/`, mais pas chargés par défaut.

```bash
mkdir -p ~/kafka-connect-plugins

# Debezium (version réglable dans scripts/env.sh)
wget https://repo1.maven.org/maven2/io/debezium/debezium-connector-postgres/3.7.1.Final/debezium-connector-postgres-3.7.1.Final-plugin.tar.gz
tar -xzf debezium-connector-postgres-3.7.1.Final-plugin.tar.gz -C ~/kafka-connect-plugins

# Connecteurs fichier
mkdir -p ~/kafka-connect-plugins/connect-file
cp ~/kafka/libs/connect-file-*.jar ~/kafka-connect-plugins/connect-file/

ls ~/kafka-connect-plugins
```

**Ce que vous devez voir** : deux dossiers, `debezium-connector-postgres` et `connect-file`. Chaque sous-dossier de `plugin.path` est un plugin, chargé séparément des autres : deux connecteurs peuvent ainsi utiliser des versions différentes d'une même bibliothèque.

> Script équivalent : `./scripts/03_installer_plugins.sh`

#### 3.2 Comprendre la configuration du worker

```bash
cat config/connect-distributed.properties.modele
```

| Réglage | Rôle |
| --- | --- |
| `bootstrap.servers` | Le cluster Kafka. |
| `group.id=connect-atelier5` | Le nom du cluster Connect : les workers qui partagent ce nom se répartissent les connecteurs. |
| `key.converter`, `value.converter` | Le format écrit dans Kafka : JSON. |
| `*.schemas.enable=false` | Ne pas joindre le schéma à chaque message : les messages restent lisibles. L'atelier 6 utilisera Avro et Schema Registry. |
| `config/offset/status.storage.topic` | Les 3 topics internes, répliqués 3 fois. |
| `listeners=http://localhost:8083` | L'adresse de l'API REST. |
| `plugin.path` | Le dossier des plugins. Le script remplace `__PLUGINS_DIR__` par le vrai chemin. |

#### 3.3 Démarrer le worker

```bash
./scripts/04_demarrer_connect.sh
```

Le script génère `config/connect-distributed.properties`, démarre le worker en arrière-plan (`connect-distributed.sh -daemon`), puis attend que l'API REST réponde. Le démarrage prend 15 à 30 secondes.

**Ce que vous devez voir** : une réponse du type `{"version":"4.4.0","commit":"...","kafka_cluster_id":"..."}`.

**Interrogez l'API REST** :

```bash
# Les plugins de connecteurs que le worker a trouvés
curl -s localhost:8083/connector-plugins | jq

# Les connecteurs déployés (aucun pour l'instant)
curl -s localhost:8083/connectors | jq
```

- `curl -s` envoie une requête HTTP `GET`, sans afficher de barre de progression.
- `| jq` met en forme le JSON.

**Ce que vous devez voir** : parmi les plugins, `io.debezium.connector.postgresql.PostgresConnector`, `org.apache.kafka.connect.file.FileStreamSourceConnector` et `...FileStreamSinkConnector`, plus les connecteurs MirrorMaker fournis avec Kafka. La liste des connecteurs est vide : `[]`.

Vérifiez que les topics internes ont été créés :

```bash
kafka-topics.sh --bootstrap-server $BS --list | grep connect-
```

**Ce que vous devez voir** : `connect-configs`, `connect-offsets`, `connect-status`.

> Les journaux du worker sont dans `~/kafka-logs/connect/connect.log`. En cas de problème, c'est le premier fichier à lire : `tail -50 ~/kafka-logs/connect/connect.log`.

### Étape 4 — Premier connecteur : un fichier vers Kafka

Avant la base de données, un connecteur très simple : chaque ligne ajoutée à un fichier devient un message.

```bash
mkdir -p /tmp/atelier5
echo "première ligne" > /tmp/atelier5/entree.txt
cat connecteurs/fichier-source.json
```

```json
{
  "name": "fichier-source",
  "config": {
    "connector.class": "org.apache.kafka.connect.file.FileStreamSourceConnector",
    "tasks.max": "1",
    "file": "/tmp/atelier5/entree.txt",
    "topic": "fichier-lignes"
  }
}
```

| Champ | Rôle |
| --- | --- |
| `name` | Le nom du connecteur, unique dans le cluster Connect. |
| `connector.class` | La classe Java du connecteur, c'est-à-dire le plugin à utiliser. |
| `tasks.max` | Le nombre maximal de tâches. |
| `file`, `topic` | Les réglages propres à ce connecteur : le fichier à lire, le topic où écrire. |

**Créez le connecteur** en envoyant ce JSON à l'API REST :

```bash
curl -s -X POST -H "Content-Type: application/json" \
  --data @connecteurs/fichier-source.json localhost:8083/connectors | jq
```

- `-X POST` : une requête de création.
- `-H "Content-Type: application/json"` : le corps de la requête est du JSON.
- `--data @fichier` : envoyer le contenu du fichier comme corps de la requête.

**Vérifiez son état** :

```bash
curl -s localhost:8083/connectors/fichier-source/status | jq
```

**Ce que vous devez voir** : `"state": "RUNNING"` pour le connecteur et pour sa tâche `0`.

Dans un **deuxième terminal**, lisez le topic :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic fichier-lignes --from-beginning
```

Dans le premier terminal, ajoutez des lignes au fichier :

```bash
echo "deuxième ligne" >> /tmp/atelier5/entree.txt
echo "troisième ligne" >> /tmp/atelier5/entree.txt
```

**Ce que vous devez voir** : chaque ligne apparaît dans le consumer, entre guillemets (`"deuxième ligne"`) : c'est une chaîne de caractères au format JSON.

**Où en est le connecteur ?** Connect mémorise la progression de chaque connecteur source : ses **offsets source**, ici la position dans le fichier.

```bash
curl -s localhost:8083/connectors/fichier-source/offsets | jq
```

**Ce que vous devez voir** : un objet `partition` (le nom du fichier) et un objet `offset` (une position en octets). Si le worker redémarre, la lecture reprendra à cette position, sans renvoyer les anciennes lignes.

Supprimez ce connecteur de démonstration :

```bash
curl -s -X DELETE localhost:8083/connectors/fichier-source
```

> **Les connecteurs fichier sont des démonstrations** : ils ne gèrent qu'un fichier, sur la machine du worker, sans tolérance aux pannes. Ne les utilisez pas en production.

### Étape 5 — La capture en temps réel : PostgreSQL vers Kafka

```bash
cat connecteurs/postgres-cdc.json
```

| Réglage | Rôle |
| --- | --- |
| `connector.class` | Le connecteur Debezium pour PostgreSQL. |
| `database.hostname`, `port`, `user`, `password`, `dbname` | La connexion à la base, avec l'utilisateur **`debezium`**. |
| `topic.prefix=boutique` | Le préfixe des topics. Debezium écrit les changements de la table `public.commandes` dans le topic **`boutique.public.commandes`** (préfixe, schéma, table). |
| `table.include.list=public.commandes` | Les tables à capter. |
| `plugin.name=pgoutput` | Le module de réplication logique intégré à PostgreSQL. **Indispensable** : la valeur par défaut de Debezium (`decoderbufs`) exige une extension à installer. |
| `slot.name=debezium_boutique` | Le nom du slot de réplication que Debezium crée dans PostgreSQL. |
| `publication.name=dbz_publication` | La publication créée à l'étape 2. |
| `publication.autocreate.mode=disabled` | Debezium utilise la publication existante, sans essayer d'en créer une (ce qui exigerait plus de droits). |
| `snapshot.mode=initial` | Au premier démarrage, copier les lignes existantes, puis suivre les changements. |
| `decimal.handling.mode=string` | Écrire les montants sous forme de texte (`"349.90"`). Par défaut, Debezium les code en binaire, illisible en JSON. |

**Créez le connecteur** :

```bash
curl -s -X POST -H "Content-Type: application/json" \
  --data @connecteurs/postgres-cdc.json localhost:8083/connectors | jq
sleep 5
curl -s localhost:8083/connectors/postgres-cdc/status | jq
```

**Ce que vous devez voir** : `RUNNING` pour le connecteur et sa tâche. Si la tâche est `FAILED`, le champ `trace` donne l'erreur : voir [Erreurs fréquentes](#erreurs-fréquentes).

**Vérifiez le slot de réplication côté PostgreSQL** :

```bash
sudo -u postgres psql -d boutique -c "SELECT slot_name, plugin, active FROM pg_replication_slots;"
```

**Ce que vous devez voir** : le slot `debezium_boutique`, plugin `pgoutput`, `active = t` (*true*). Debezium est branché sur le journal.

**Lisez le topic** dans le **deuxième terminal**, en affichant les clés :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic boutique.public.commandes --from-beginning \
  --formatter-property print.key=true --formatter-property key.separator=" => "
```

**Ce que vous devez voir** : 3 messages, un par commande existante (la **copie initiale**). Par exemple, mis en forme :

```
{"id":1} => {
  "before": null,
  "after": {"id":1, "client":"alice", "produit":"Vélo de ville", "montant":"349.90",
            "statut":"NOUVELLE", "cree_le":"2026-12-18T09:12:03.512345Z"},
  "source": {"version":"3.7.1.Final", "connector":"postgresql", "name":"boutique",
             "db":"boutique", "schema":"public", "table":"commandes", "snapshot":"first", "lsn":26805120, ...},
  "op": "r",
  "ts_ms": 1766049125000,
  ...
}
```

| Partie | Signification |
| --- | --- |
| Clé `{"id":1}` | La **clé primaire** de la ligne. Tous les événements d'une même commande vont donc dans la même partition, dans l'ordre (atelier 2). |
| `before` | La ligne **avant** le changement (`null` pour une création). |
| `after` | La ligne **après** le changement (`null` pour une suppression). |
| `op` | L'opération : `r` lecture de la copie initiale, `c` création, `u` modification, `d` suppression. |
| `source` | D'où vient l'événement : base, table, position dans le journal (`lsn`), copie initiale ou non… |
| `ts_ms` | Quand Debezium a traité l'événement. `source.ts_ms` donne l'heure du changement dans la base. |

Laissez ce consumer ouvert. **C'est le moment clé de l'atelier** : dans le premier terminal, insérez une commande.

```bash
psql "$PSQL_APP" -c "INSERT INTO commandes (client, produit, montant) VALUES ('dora', 'Pompe', 15.00);"
```

**Ce que vous devez voir** : dans la seconde qui suit, un nouveau message apparaît dans le consumer, avec `"op":"c"`, `"before":null` et la nouvelle ligne dans `after`. **Chaque ligne ajoutée dans la table est captée en temps réel**, sans que l'application sache que Kafka existe.

Insérez-en plusieurs d'un coup :

```bash
psql "$PSQL_APP" -c "INSERT INTO commandes (client, produit, montant) VALUES
  ('elias', 'Sacoche', 39.90), ('farah', 'Casque', 59.00), ('alice', 'Antivol', 24.50);"
```

**Ce que vous devez voir** : 3 événements `c`, un par ligne.

**Modifiez une commande** :

```bash
psql "$PSQL_APP" -c "UPDATE commandes SET statut = 'PAYEE' WHERE client = 'alice';"
```

**Ce que vous devez voir** : un événement `"op":"u"`, avec l'ancienne ligne (`"statut":"NOUVELLE"`) dans `before` et la nouvelle (`"statut":"PAYEE"`) dans `after`. C'est `REPLICA IDENTITY FULL` qui permet d'avoir `before` complet.

**Supprimez une commande** :

```bash
psql "$PSQL_APP" -c "DELETE FROM commandes WHERE client = 'elias';"
```

**Ce que vous devez voir** : deux messages.

1. Un événement `"op":"d"`, avec la ligne supprimée dans `before` et `"after":null`.
2. Un message de même clé et **sans valeur** (`null`) : un **tombstone**. Sur un topic compacté (atelier 2, étape 8), il permet d'effacer définitivement cette clé.

**Vérifiez les topics créés** :

```bash
kafka-topics.sh --bootstrap-server $BS --describe --topic boutique.public.commandes
```

Le topic a été créé automatiquement à la première écriture, avec les valeurs par défaut du cluster (3 partitions, RF = 3).

### Étape 6 — Aucune perte, même quand Kafka Connect est arrêté

C'est le grand avantage du slot de réplication. **Arrêtez le worker** :

```bash
./scripts/05_arreter_connect.sh
```

Pendant qu'il est arrêté, l'application continue de travailler :

```bash
psql "$PSQL_APP" -c "INSERT INTO commandes (client, produit, montant) VALUES ('gael', 'Vélo de ville', 349.90);"
psql "$PSQL_APP" -c "UPDATE commandes SET statut = 'PAYEE' WHERE client = 'farah';"
sudo -u postgres psql -d boutique -c "SELECT slot_name, active FROM pg_replication_slots;"
```

**Ce que vous devez voir** : le consumer du deuxième terminal ne reçoit rien, et le slot est inactif (`active = f`). PostgreSQL **garde** dans son journal tout ce qui n'a pas été lu par ce slot.

**Redémarrez le worker** :

```bash
./scripts/04_demarrer_connect.sh
```

**Ce que vous devez voir** : quelques secondes après le redémarrage, les deux changements faits pendant l'arrêt (création de la commande de `gael`, paiement de `farah`) arrivent dans le consumer. Pas de doublon de la copie initiale : Debezium a repris à sa position enregistrée dans `connect-offsets`.

**Mise en pause** : un connecteur peut aussi être suspendu sans arrêter le worker.

```bash
curl -s -X PUT localhost:8083/connectors/postgres-cdc/pause
curl -s localhost:8083/connectors/postgres-cdc/status | jq '.connector.state'
curl -s -X PUT localhost:8083/connectors/postgres-cdc/resume
```

`jq '.connector.state'` extrait un seul champ de la réponse. **Ce que vous devez voir** : `"PAUSED"`, puis le connecteur repart à la reprise.

### Étape 7 — Un connecteur sink : de Kafka vers un fichier

On archive maintenant les événements du topic dans un fichier, avec un connecteur **sink**.

```bash
cat connecteurs/archive-commandes.json
```

Ce connecteur lit `boutique.public.commandes` (`topics`) et écrit chaque message dans `/tmp/atelier5/archive-commandes.jsonl`. Il remplace les convertisseurs du worker par `StringConverter` : le message est recopié tel quel, comme du texte, au lieu d'être décodé puis réécrit. Un réglage de connecteur l'emporte toujours sur celui du worker.

```bash
curl -s -X POST -H "Content-Type: application/json" \
  --data @connecteurs/archive-commandes.json localhost:8083/connectors | jq '.name'
sleep 5
tail -f /tmp/atelier5/archive-commandes.jsonl
```

**Ce que vous devez voir** : tous les événements depuis le début du topic, une ligne JSON par événement. Les tombstones apparaissent comme `null`. Laissez `tail -f` ouvert et insérez une commande depuis un autre terminal : elle apparaît dans le fichier.

Un connecteur sink est un **consumer** : il appartient au groupe `connect-<nom du connecteur>`.

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group connect-archive-commandes
```

**Ce que vous devez voir** : les offsets et le lag du connecteur, exactement comme pour les groupes de l'atelier 4.

### Étape 8 — Les erreurs et la file d'erreurs (DLQ)

Que fait un sink qui reçoit un message qu'il ne sait pas lire ? Par défaut, sa tâche **s'arrête** (`FAILED`) et plus rien n'avance. Avec une DLQ, il range le message fautif à part et continue.

```bash
cat connecteurs/archive-avec-dlq.json
```

| Réglage | Rôle |
| --- | --- |
| `errors.tolerance=all` | Ignorer les messages impossibles à convertir ou à transformer, au lieu de s'arrêter (`none` par défaut). |
| `errors.deadletterqueue.topic.name` | Le topic où ranger ces messages. **Uniquement pour les connecteurs sink.** |
| `errors.deadletterqueue.context.headers.enable=true` | Ajouter aux messages de la DLQ des en-têtes qui décrivent l'erreur. |
| `errors.log.enable`, `errors.log.include.messages` | Écrire aussi l'erreur et le message dans le journal du worker. |

Ce connecteur lit le topic `commandes-json` avec le convertisseur JSON du worker : un message qui n'est pas du JSON valide provoquera une erreur de conversion.

```bash
kafka-topics.sh --bootstrap-server $BS --create --topic commandes-json --partitions 1 --replication-factor 3
curl -s -X POST -H "Content-Type: application/json" \
  --data @connecteurs/archive-avec-dlq.json localhost:8083/connectors | jq '.name'
```

Envoyez deux messages valides et un invalide :

```bash
kafka-console-producer.sh --bootstrap-server $BS --topic commandes-json
```

Tapez, ligne par ligne :

```
{"id": 100, "client": "hugo", "montant": 12.5}
ceci n'est pas du JSON
{"id": 101, "client": "iris", "montant": 30}
```

Quittez avec `Ctrl+C`, attendez quelques secondes, puis vérifiez :

```bash
cat /tmp/atelier5/commandes-json.txt
curl -s localhost:8083/connectors/archive-avec-dlq/status | jq '.tasks[0].state'
kafka-console-consumer.sh --bootstrap-server $BS --topic dlq-commandes-json --from-beginning \
  --formatter-property print.headers=true --timeout-ms 10000
```

**Ce que vous devez voir** :

- dans le fichier, les deux messages valides (au format `{id=100, client=hugo, montant=12.5}` : le connecteur fichier écrit l'objet décodé tel que Java l'affiche) ;
- la tâche toujours `RUNNING` ;
- dans la DLQ, le message `ceci n'est pas du JSON`, précédé d'en-têtes `__connect.errors.*` : topic, partition et offset d'origine, nom du connecteur, classe et message de l'exception.

> **Une DLQ ne sert que si quelqu'un la surveille.** Les messages qui y arrivent signalent un problème à corriger : alertez sur son contenu (atelier 9), puis réinjectez les messages une fois la cause corrigée (chapitre 5 du cours).

**À vous** : modifiez la configuration pour revenir à `errors.tolerance=none`. L'API accepte une nouvelle configuration complète avec `PUT /connectors/<nom>/config` : le corps contient alors **seulement** l'objet `config`, sans `name`. Envoyez ensuite un nouveau message invalide et observez l'état de la tâche. Puis redémarrez-la :

```bash
curl -s -X POST "localhost:8083/connectors/archive-avec-dlq/restart?includeTasks=true&onlyFailed=true"
```

Pourquoi la tâche échoue-t-elle à nouveau aussitôt ? Comment s'en sortir ? (Indice : reset des offsets du groupe `connect-archive-avec-dlq`, atelier 4.)

### Étape 9 — Transformer les messages au passage (SMT)

Les événements Debezium sont riches, mais beaucoup d'applications veulent seulement **l'état actuel de la ligne**. La SMT `ExtractNewRecordState`, fournie avec Debezium, aplatit l'événement : elle ne garde que `after`, avec les champs demandés en plus.

```bash
cat connecteurs/postgres-cdc-simplifie.json
```

Par rapport à `postgres-cdc.json`, ce fichier ne contient que l'objet `config` (pour un `PUT`), avec 3 lignes de plus :

```json
"transforms": "simplifier",
"transforms.simplifier.type": "io.debezium.transforms.ExtractNewRecordState",
"transforms.simplifier.add.fields": "op,source.ts_ms"
```

- `transforms` : la liste des transformations, chacune avec un nom choisi (`simplifier`).
- `transforms.<nom>.type` : la classe de la transformation.
- `add.fields` : ajouter l'opération et l'heure du changement, sous les noms `__op` et `__source_ts_ms`.

**Mettez à jour la configuration du connecteur**, sans le supprimer :

```bash
curl -s -X PUT -H "Content-Type: application/json" \
  --data @connecteurs/postgres-cdc-simplifie.json localhost:8083/connectors/postgres-cdc/config | jq '.name'
psql "$PSQL_APP" -c "INSERT INTO commandes (client, produit, montant) VALUES ('jade', 'Pompe', 15.00);"
```

**Ce que vous devez voir** dans le consumer de l'étape 5 :

```
{"id":9} => {"id":9,"client":"jade","produit":"Pompe","montant":"15.00","statut":"NOUVELLE","cree_le":"...","__op":"c","__source_ts_ms":...}
```

La ligne, à plat, directement exploitable. Les anciens messages du topic gardent le format complet : un topic peut mélanger les deux formats, et les consumers doivent s'y préparer. La partie B gère les deux.

Revenez à la configuration complète en renvoyant l'objet `config` de `postgres-cdc.json` :

```bash
jq '.config' connecteurs/postgres-cdc.json | curl -s -X PUT -H "Content-Type: application/json" \
  --data @- localhost:8083/connectors/postgres-cdc/config | jq '.name'
```

`jq '.config'` extrait l'objet `config` du fichier ; `--data @-` envoie ce que `curl` reçoit par le `|`.

### Étape 10 — Bien arrêter : le slot de réplication

Gardez le connecteur `postgres-cdc` pour la partie B. Mais retenez la règle : **supprimer un connecteur Debezium ne supprime pas son slot** dans PostgreSQL. Un slot sans lecteur empêche PostgreSQL de libérer son journal, qui grossit jusqu'à remplir le disque.

Pour voir combien de journal un slot retient :

```bash
sudo -u postgres psql -d boutique -c "SELECT slot_name, active,
  pg_size_pretty(pg_wal_lsn_diff(pg_current_wal_lsn(), restart_lsn)) AS journal_retenu
  FROM pg_replication_slots;"
```

En fin d'atelier, ou pour repartir de zéro, le script `./scripts/06_nettoyer.sh` supprime les connecteurs **et** le slot.

### Récapitulatif des commandes natives

| Besoin | Commande |
| --- | --- |
| Requête SQL en superutilisateur | `sudo -u postgres psql -d boutique -c "..."` |
| Requête SQL en tant qu'application | `psql "host=localhost dbname=boutique user=boutique_app password=app_mdp" -c "..."` |
| Activer la réplication logique | `ALTER SYSTEM SET wal_level = logical;` puis redémarrer PostgreSQL |
| Voir les slots de réplication | `SELECT slot_name, plugin, active FROM pg_replication_slots;` |
| Démarrer / arrêter le worker | `./scripts/04_demarrer_connect.sh` / `./scripts/05_arreter_connect.sh` |
| Lister les plugins | `curl -s localhost:8083/connector-plugins \| jq` |
| Créer un connecteur | `curl -s -X POST -H "Content-Type: application/json" --data @fichier.json localhost:8083/connectors` |
| État d'un connecteur | `curl -s localhost:8083/connectors/<nom>/status \| jq` |
| Remplacer la configuration | `curl -s -X PUT -H "Content-Type: application/json" --data @config.json localhost:8083/connectors/<nom>/config` |
| Pause / reprise | `curl -s -X PUT localhost:8083/connectors/<nom>/pause` (`/resume`) |
| Redémarrer ce qui a échoué | `curl -s -X POST "localhost:8083/connectors/<nom>/restart?includeTasks=true&onlyFailed=true"` |
| Offsets d'un connecteur | `curl -s localhost:8083/connectors/<nom>/offsets \| jq` |
| Supprimer un connecteur | `curl -s -X DELETE localhost:8083/connectors/<nom>` |

---

## Partie B — Code Java

Trois programmes reconstituent la chaîne complète : une **application** qui écrit dans PostgreSQL sans connaître Kafka, un **consumer** qui comprend les événements Debezium, et un petit outil d'**administration** de Kafka Connect.

### B.1 Le module de l'atelier

```bash
cd ~/kafka-ateliers/KAFKA_JAVA
mvn -q -pl atelier-05-connect compile
```

Le module ajoute deux dépendances, déclarées dans le `pom.xml` :

| Dépendance | Rôle |
| --- | --- |
| `org.postgresql:postgresql` | Le **pilote JDBC** de PostgreSQL : il permet à un programme Java d'envoyer des requêtes SQL. JDBC (*Java Database Connectivity*) est l'interface standard de Java pour les bases de données. |
| `com.fasterxml.jackson.core:jackson-databind` | **Jackson**, la bibliothèque JSON la plus utilisée en Java, pour lire les événements Debezium. |

| Fichier | Rôle |
| --- | --- |
| `ApplicationBoutique.java` | Écrit des commandes dans PostgreSQL toutes les 2 secondes, et en passe certaines au statut `PAYEE`. |
| `SuiviCommandes.java` | Lit `boutique.public.commandes` et traduit chaque événement en phrase. |
| `AdminConnect.java` | Affiche l'état des connecteurs et redémarre ceux qui ont échoué, via l'API REST. |

### B.2 L'application qui écrit en base : `ApplicationBoutique.java`

```java
try (Connection conn = DriverManager.getConnection(URL, "boutique_app", "app_mdp");
     PreparedStatement insertion = conn.prepareStatement(
         "INSERT INTO commandes (client, produit, montant) VALUES (?, ?, ?) RETURNING id")) {
    insertion.setString(1, client);
    insertion.setString(2, produit);
    insertion.setBigDecimal(3, montant);
    ResultSet rs = insertion.executeQuery();   // RETURNING renvoie le numéro attribué
}
```

| Notion | Explication |
| --- | --- |
| `DriverManager.getConnection` | Ouvre une connexion à la base, avec l'URL JDBC `jdbc:postgresql://localhost:5432/boutique` et l'utilisateur **de l'application**. |
| `PreparedStatement` et `?` | Une requête préparée : les `?` sont remplacés par des valeurs, de façon sûre. Ne construisez jamais une requête SQL en collant du texte saisi par un utilisateur : c'est la porte ouverte aux **injections SQL**. |
| `RETURNING id` | PostgreSQL renvoie l'`id` attribué automatiquement à la nouvelle ligne. |
| `BigDecimal` | Le type Java des montants exacts : un `double` introduirait des erreurs d'arrondi. |
| Autocommit | Par défaut, JDBC valide chaque requête dès qu'elle est exécutée : chaque `INSERT` est aussitôt visible, et aussitôt capté par Debezium. |

**Remarquez** : ce programme ne contient aucune ligne de code Kafka. C'est tout l'intérêt du CDC : on branche Kafka sur une application **existante**, sans la modifier.

### B.3 Comprendre les événements Debezium : `SuiviCommandes.java`

```java
JsonNode evt = JSON.readTree(valeur);          // le texte JSON devient un arbre
String op = evt.get("op").asText();            // "c", "u", "d" ou "r"
JsonNode avant = evt.get("before");
JsonNode apres = evt.get("after");
long delai = evt.get("ts_ms").asLong() - evt.get("source").get("ts_ms").asLong();
```

| Notion | Explication |
| --- | --- |
| `ObjectMapper.readTree` | Jackson transforme le texte JSON en `JsonNode`, un arbre que l'on parcourt avec `get("champ")`. `path("champ")` fait pareil, mais renvoie un nœud vide au lieu de `null` si le champ manque. |
| `switch` sur `op` | Chaque opération a son traitement : `c` et `r` montrent `after`, `u` compare `before` et `after` colonne par colonne, `d` montre `before`. |
| Délai de capture | `ts_ms` (traitement par Debezium) moins `source.ts_ms` (changement dans la base) : le temps mis pour sortir le changement de PostgreSQL. |
| Tombstone | Une valeur `null` : le programme l'affiche sans essayer de la lire. |
| Format simplifié | Sans champ `op`, le message est une ligne aplatie par la SMT de l'étape 9 : le programme lit alors `__op`. |

**Le scénario** (trois terminaux) :

1. Terminal 1, le consumer :
   ```bash
   mvn -q -pl atelier-05-connect exec:java
   ```
   **Ce que vous devez voir** : l'historique complet traduit en phrases : `[EXISTANTE]` pour la copie initiale, puis `[NOUVELLE]`, `[MODIFIÉE] commande 4 : statut: NOUVELLE -> PAYEE`, `[SUPPRIMÉE]`, les tombstones…
2. Terminal 2, l'application :
   ```bash
   mvn -q -pl atelier-05-connect exec:java -Dexec.mainClass=fr.formation.kafka.atelier05.ApplicationBoutique
   ```
   **Ce que vous devez voir** dans le terminal 1, au rythme de l'application : chaque `INSERT` devient un `[NOUVELLE]`, chaque `UPDATE` un `[MODIFIÉE]`, avec un délai de capture de quelques dizaines de millisecondes.
3. Terminal 3, une suppression à la main :
   ```bash
   psql "$PSQL_APP" -c "DELETE FROM commandes WHERE id = (SELECT max(id) FROM commandes);"
   ```
   **Ce que vous devez voir** : un `[SUPPRIMÉE]` pour la dernière commande créée, suivi de son tombstone.

### B.4 Piloter Kafka Connect par le code : `AdminConnect.java`

```java
HttpRequest requete = HttpRequest.newBuilder(URI.create(CONNECT_URL + "/connectors?expand=status"))
        .method("GET", HttpRequest.BodyPublishers.noBody()).build();
HttpResponse<String> reponse = HTTP.send(requete, HttpResponse.BodyHandlers.ofString());
```

| Notion | Explication |
| --- | --- |
| `java.net.http.HttpClient` | Le client HTTP intégré à Java depuis la version 11 : aucune dépendance à ajouter. |
| `GET /connectors?expand=status` | Tous les connecteurs et leur état, en une seule requête. |
| `POST /connectors/<nom>/restart?includeTasks=true&onlyFailed=true` | Redémarre le connecteur **et** ses tâches, mais seulement ce qui est en échec. |
| Pas de bibliothèque Kafka | L'API REST de Connect se pilote en HTTP depuis n'importe quel langage ou outil d'automatisation (Ansible, scripts de déploiement…). |

```bash
mvn -q -pl atelier-05-connect exec:java -Dexec.mainClass=fr.formation.kafka.atelier05.AdminConnect
```

**Exemple de résultat** :

```
archive-avec-dlq     type sink    connecteur : RUNNING
    tâche 0 sur 127.0.1.1:8083 : RUNNING
archive-commandes    type sink    connecteur : RUNNING
    tâche 0 sur 127.0.1.1:8083 : RUNNING
postgres-cdc         type source  connecteur : RUNNING
    tâche 0 sur 127.0.1.1:8083 : RUNNING
```

**Provoquez une panne** : changez le mot de passe de l'utilisateur `debezium` dans PostgreSQL, puis redémarrez le connecteur pour qu'il se reconnecte.

```bash
sudo -u postgres psql -c "ALTER ROLE debezium PASSWORD 'autre_mdp';"
curl -s -X POST "localhost:8083/connectors/postgres-cdc/restart?includeTasks=true"
sleep 10
mvn -q -pl atelier-05-connect exec:java -Dexec.mainClass=fr.formation.kafka.atelier05.AdminConnect
```

**Ce que vous devez voir** : la tâche de `postgres-cdc` en `FAILED`, avec une erreur d'authentification (`password authentication failed`). Si elle est encore `RUNNING`, Debezium est en train de réessayer : attendez quelques secondes et relancez. Remettez le bon mot de passe, puis relancez le programme avec l'argument `redemarrer` :

```bash
sudo -u postgres psql -c "ALTER ROLE debezium PASSWORD 'dbz_mdp';"
mvn -q -pl atelier-05-connect exec:java -Dexec.mainClass=fr.formation.kafka.atelier05.AdminConnect -Dexec.args="redemarrer"
```

Les changements faits pendant la panne sont captés au redémarrage, grâce au slot.

### B.5 Exercices

1. Ajoutez à `ApplicationBoutique` une suppression aléatoire toutes les 10 commandes. Vérifiez dans `SuiviCommandes` que chaque suppression produit un `[SUPPRIMÉE]` puis un tombstone.
2. Faites calculer à `SuiviCommandes` le **chiffre d'affaires en temps réel** : la somme des montants des commandes `PAYEE`, mise à jour à chaque événement. Attention aux commandes supprimées ou repassées à `NOUVELLE`.
3. Ajoutez une colonne à la table : `ALTER TABLE commandes ADD COLUMN ville VARCHAR(50);`. Que montrent les événements suivants ? Le consumer continue-t-il de fonctionner ? (L'atelier 6 montre comment Schema Registry encadre ce type d'évolution.)
4. Complétez `AdminConnect` pour qu'il affiche aussi les offsets source de `postgres-cdc` (`GET /connectors/postgres-cdc/offsets`) : que représente la valeur `lsn` ?

---

## Option Docker

PostgreSQL peut tourner dans un conteneur à la place de l'installation de l'étape 1. Le conteneur exécute le script `sql/01_creer_base.sql` à son premier démarrage, et la réplication logique est activée sur sa ligne de commande :

```bash
docker run -d --name postgres-boutique -p 5432:5432 \
  -e POSTGRES_PASSWORD=postgres \
  -v "$PWD/sql:/docker-entrypoint-initdb.d" \
  postgres:16 -c wal_level=logical

docker logs -f postgres-boutique     # attendez "database system is ready to accept connections"
```

| Option | Rôle |
| --- | --- |
| `-p 5432:5432` | Le port de PostgreSQL est publié sur votre machine : Debezium et vos programmes s'y connectent comme à une installation normale. |
| `-e POSTGRES_PASSWORD=postgres` | Le mot de passe du superutilisateur `postgres` du conteneur. |
| `-v "$PWD/sql:/docker-entrypoint-initdb.d"` | Les scripts `.sql` de ce dossier sont exécutés au **premier** démarrage. |
| `-c wal_level=logical` | Réglage passé au serveur PostgreSQL. |

Les commandes `sudo -u postgres psql ...` de l'atelier deviennent `docker exec -it postgres-boutique psql -U postgres ...`. Les commandes `psql "$PSQL_APP"` fonctionnent sans changement, si le client `psql` est installé sur votre machine (`sudo apt install -y postgresql-client`).

Kafka Connect reste installé et démarré comme à l'étape 3.

---

## Erreurs fréquentes

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| `curl: (7) Failed to connect to localhost port 8083` | Le worker n'est pas démarré, ou démarre encore. | Attendez 30 secondes ; sinon lisez `~/kafka-logs/connect/connect.log`. |
| Le plugin Debezium n'apparaît pas dans `/connector-plugins` | Mauvais `plugin.path`, ou plugin installé après le démarrage du worker. | Vérifiez `plugin.path` dans `config/connect-distributed.properties`, puis redémarrez le worker. |
| Erreur `Failed to find any class that implements Connector` à la création | Même cause : le plugin n'est pas chargé. | Idem. |
| Tâche `FAILED` : `wal_level` doit valoir `logical` | La réplication logique n'est pas activée. | `ALTER SYSTEM SET wal_level = logical;` puis **redémarrez** PostgreSQL. |
| Tâche `FAILED` : `password authentication failed` | Mot de passe ou utilisateur erroné dans la configuration du connecteur. | Corrigez `database.user` / `database.password` avec `PUT .../config`. |
| Tâche `FAILED` : `must be superuser or replication role` | L'utilisateur n'a pas le droit `REPLICATION`. | `ALTER ROLE debezium REPLICATION;` |
| Tâche `FAILED` : la publication n'existe pas | `publication.name` erroné, ou publication non créée. | Vérifiez avec `SELECT * FROM pg_publication;` |
| Tâche `FAILED` : `decoderbufs` introuvable | `plugin.name` absent : Debezium utilise sa valeur par défaut. | Ajoutez `"plugin.name": "pgoutput"`. |
| Tâche `FAILED` : le slot est déjà utilisé (*replication slot is active*) | Deux connecteurs utilisent le même `slot.name`. | Un slot par connecteur. |
| Aucun événement pour une modification ou une suppression, ou `before` vide | Table sans clé primaire, ou `REPLICA IDENTITY` par défaut. | Clé primaire obligatoire ; `ALTER TABLE ... REPLICA IDENTITY FULL;` pour un `before` complet. |
| Les montants apparaissent en texte bizarre (`"AWA="`) | Encodage binaire par défaut des `NUMERIC`. | `"decimal.handling.mode": "string"`. |
| Le disque de PostgreSQL se remplit | Slot de réplication abandonné après la suppression d'un connecteur. | `SELECT pg_drop_replication_slot('debezium_boutique');` |
| `permission denied` en lisant le fichier SQL avec `sudo -u postgres psql -f` | L'utilisateur `postgres` ne peut pas lire votre dossier personnel. | Utilisez `sudo -u postgres psql < sql/01_creer_base.sql`. |
| Un sink est bloqué en `FAILED` sur un message illisible | `errors.tolerance=none` et un message invalide dans le topic. | Corrigez la source ; activez une DLQ ; ou avancez l'offset du groupe `connect-<nom>` après le message fautif. |

Le réflexe à prendre : l'erreur est presque toujours dans le champ `trace` de `GET /connectors/<nom>/status`, ou dans `~/kafka-logs/connect/connect.log`.

---

## Résumé

- **Kafka Connect** déplace des données entre Kafka et d'autres systèmes sans code : un **worker** exécute des **connecteurs** configurés en JSON par une **API REST**.
- Un connecteur **source** écrit dans Kafka ; un connecteur **sink** lit Kafka. Un sink est un consumer du groupe `connect-<nom>`.
- Les connecteurs sont des **plugins** à installer dans `plugin.path` ; seuls les connecteurs fichier de démonstration sont fournis avec Kafka.
- Le **CDC** avec **Debezium** lit le journal (WAL) de PostgreSQL grâce à la **réplication logique** (`wal_level=logical`, `pgoutput`, une **publication** et un **slot**). Chaque insertion, modification ou suppression devient un événement, **en temps réel**, sans modifier l'application.
- Un événement Debezium contient `before`, `after`, `op` (`c`, `u`, `d`, `r`) et `source` ; une suppression est suivie d'un **tombstone**.
- Le **slot** garantit qu'aucun changement n'est perdu quand Connect est arrêté ; il doit être **supprimé** avec le connecteur.
- Une **DLQ** (`errors.tolerance=all`, `errors.deadletterqueue.topic.name`) évite qu'un message invalide bloque un sink.
- Une **SMT** transforme chaque message au passage, par exemple `ExtractNewRecordState` pour aplatir les événements.
- Sécurité de base : **un utilisateur par usage**, avec le minimum de droits (`REPLICATION` + `SELECT` pour Debezium).

## Questions de vérification

1. Quelle est la différence entre un connecteur source et un connecteur sink ? Donnez un exemple de chacun.
2. Pourquoi le CDC par lecture du journal capte-t-il les suppressions, alors qu'une requête `SELECT` régulière ne le peut pas ?
3. Kafka Connect est arrêté pendant une heure. Les changements faits dans la base pendant ce temps sont-ils perdus ? Pourquoi ?
4. Une commande passe de `NOUVELLE` à `PAYEE`. Décrivez l'événement Debezium produit : valeurs de `op`, `before` et `after`.
5. Pourquoi faut-il supprimer le slot de réplication quand on supprime définitivement un connecteur Debezium ?

<details>
<summary>Réponses</summary>

1. Un source écrit dans Kafka depuis un système externe (Debezium : PostgreSQL vers Kafka) ; un sink écrit un topic vers un système externe (le connecteur fichier : Kafka vers un fichier ; un connecteur Elasticsearch ou JDBC en production).
2. Une ligne supprimée n'apparaît plus dans un `SELECT` : rien ne la distingue d'une ligne qui n'a jamais existé. Le journal, lui, contient l'opération de suppression elle-même.
3. Non : le slot de réplication oblige PostgreSQL à garder le journal non lu, et Debezium reprend à sa dernière position enregistrée dans `connect-offsets`.
4. `op` vaut `u` ; `before` contient la ligne avec `statut` à `NOUVELLE` (complète grâce à `REPLICA IDENTITY FULL`) ; `after` contient la ligne avec `statut` à `PAYEE`.
5. Un slot sans lecteur empêche PostgreSQL de libérer son journal, qui grossit jusqu'à remplir le disque.

</details>

## Bonus

### Bonus 1 — Capter une deuxième table

Créez une table `clients` (avec une clé primaire), ajoutez-la à la publication et au connecteur :

```sql
-- en superutilisateur, dans la base boutique
CREATE TABLE clients (id SERIAL PRIMARY KEY, nom VARCHAR(50), ville VARCHAR(50));
ALTER TABLE clients OWNER TO boutique_app;
ALTER TABLE clients REPLICA IDENTITY FULL;
GRANT SELECT ON clients TO debezium;
ALTER PUBLICATION dbz_publication ADD TABLE clients;
```

Puis modifiez `table.include.list` du connecteur en `public.commandes,public.clients`, avec `PUT .../config`. Insérez un client : dans quel topic arrive l'événement ?

### Bonus 2 — Deux workers : la tolérance aux pannes de Connect

Démarrez un second worker sur la même machine avec le même `group.id`, mais un autre port REST (`listeners=http://localhost:8084`). Les deux workers forment un cluster Connect. Arrêtez celui qui exécute la tâche `postgres-cdc` (voir `worker_id` dans `/status`) : la tâche est reprise par l'autre worker, et la capture continue.

### Bonus 3 — Pour le projet Vélib

Le projet final collecte l'état des stations JCDecaux. On voudrait aussi **historiser** ces états dans PostgreSQL pour des analyses ultérieures. Avec ce que vous savez maintenant :

- Ce besoin correspond-il à un connecteur source ou sink ?
- Pourquoi le connecteur fichier de l'atelier ne convient-il pas à la production ?
- Quel risque une DLQ permet-elle d'éviter si l'API JCDecaux renvoie un jour un message mal formé ?

---

*Atelier suivant : **Atelier 6 — Schema Registry**.*

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur.*
