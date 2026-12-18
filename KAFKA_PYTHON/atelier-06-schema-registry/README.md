# Atelier 6 — Schema Registry

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](../LICENCE.md)).

| Durée | Niveau | Chapitre du cours | Version Python |
| --- | --- | --- | --- |
| 2 h 30 (1 h 30 de commandes + 1 h de code) | Intermédiaire | Chapitre 6 : formats JSON, Avro, Protobuf ; Schema Registry ; compatibilité des schémas | Python 3.10+ · confluent-kafka[avro] 2.16.2 |

## Objectifs

À la fin de cet atelier, vous saurez :

1. Expliquer pourquoi un **contrat de données** est nécessaire entre producers et consumers.
2. Écrire un **schéma Avro** et l'enregistrer dans **Schema Registry**.
3. Produire et consommer des messages **Avro**, et voir comment le message transporte l'**identifiant du schéma**.
4. Faire **évoluer** un schéma sans casser les consumers, et reconnaître une évolution **incompatible**.
5. Choisir un **mode de compatibilité** (`BACKWARD`, `FORWARD`, `FULL`…).
6. Brancher Kafka Connect et Debezium sur Schema Registry.
7. Utiliser les sérialiseurs Avro dans une application Python.

## Prérequis

- **Ateliers 1 à 5 terminés** : cluster démarré ; pour l'étape 8, PostgreSQL et Kafka Connect de l'atelier 5.
- Environ 1 Go de disque pour Confluent Platform, et 1 Go de mémoire libre.
- Dans chaque terminal :

  ```bash
  export BS=localhost:9092,localhost:9192,localhost:9292
  export SR=http://localhost:8081
  cd ~/kafka-ateliers/KAFKA_PYTHON/atelier-06-schema-registry
  ```

  `$SR` est l'adresse de Schema Registry, utilisée dans toutes les commandes `curl`.

**Contenu du dossier** :

| Dossier | Contenu |
| --- | --- |
| [`schemas/`](schemas/) | Les schémas Avro de la commande : version 1, version 2 (compatible), version 3 incompatible, version 3 corrigée. |
| [`scripts/`](scripts/) | Installation de Confluent Community, démarrage et arrêt de Schema Registry, installation du convertisseur Avro pour Connect. |
| [`config/`](config/) | La configuration de Schema Registry. |
| [`connecteurs/`](connecteurs/) | Le connecteur Debezium en Avro (étape 8). |

> **Licence.** Schema Registry et REST Proxy (atelier 7) font partie de **Confluent Platform Community**, sous licence *Confluent Community License* : gratuite, y compris en production, mais ce n'est pas une licence open source au sens strict (elle interdit de revendre ces composants sous forme de service en ligne). Une alternative sous licence Apache 2.0 existe : **Apicurio Registry**, compatible avec l'API de Confluent.

## Déroulé

| Partie | Contenu | Durée |
| --- | --- | --- |
| Notions | Schéma, Avro, sujet, compatibilité | 15 min |
| Partie A | Commandes natives, en 9 étapes | 1 h 15 |
| Partie B | Code Python : administrer les schémas, produire et consommer en Avro | 1 h |
| Fin | Erreurs fréquentes, résumé, questions, bonus | — |

---

## Les notions à connaître

| Notion | Explication |
| --- | --- |
| **Contrat de données** | L'accord entre producers et consumers sur la forme des messages : quels champs, de quels types. Kafka ne vérifie rien : il transporte des octets. Sans contrat, un producer peut renommer un champ et casser tous les consumers. |
| **Schéma** | La description formelle de ce contrat : noms et types des champs, valeurs par défaut. |
| **Avro** | Un format de données **binaire**, compact, toujours accompagné d'un schéma écrit en JSON (fichiers `.avsc`). C'est le format le plus utilisé avec Kafka. Schema Registry gère aussi **Protobuf** et **JSON Schema**. |
| **Schema Registry** | Un serveur, séparé de Kafka, qui **stocke et versionne** les schémas, et **vérifie** qu'une nouvelle version respecte les règles de compatibilité. Il stocke tout dans un topic Kafka, `_schemas`. |
| **Sujet** (*subject*) | Le nom sous lequel les versions d'un schéma sont rangées. Par défaut : `<topic>-value` pour les valeurs et `<topic>-key` pour les clés. |
| **Version** | Chaque schéma accepté pour un sujet reçoit un numéro de version : 1, 2, 3… |
| **Identifiant de schéma** | Un numéro unique dans tout le registre. C'est lui que l'on écrit dans chaque message. |
| **Format du message** | `0` (1 octet, dit « magique ») + identifiant du schéma (4 octets) + données Avro. Le message ne contient **pas** le schéma entier : quelques octets suffisent. |
| **Sérialiseur / désérialiseur Avro** | Le code, côté producer et consumer, qui transforme un objet en octets Avro (et inversement), en dialoguant avec le registre. |
| **Schéma d'écriture / de lecture** | Le schéma avec lequel un message a été écrit, et celui avec lequel un consumer le lit. Avro sait passer de l'un à l'autre si les règles de compatibilité sont respectées. |
| **Compatibilité** | La règle qu'une nouvelle version doit respecter par rapport aux anciennes. Par défaut : **`BACKWARD`**. |

### Les modes de compatibilité

| Mode | Garantie | Changements autorisés (Avro) | Qui mettre à jour en premier ? |
| --- | --- | --- | --- |
| `BACKWARD` (défaut) | Un consumer qui utilise le **nouveau** schéma lit les **anciens** messages. | Supprimer un champ ; ajouter un champ **avec valeur par défaut**. | Les consumers |
| `FORWARD` | Un consumer qui utilise l'**ancien** schéma lit les **nouveaux** messages. | Ajouter un champ ; supprimer un champ qui avait une valeur par défaut. | Les producers |
| `FULL` | Les deux à la fois. | Ajouter ou supprimer seulement des champs **avec valeur par défaut**. | Peu importe |
| `NONE` | Aucune vérification. | Tout, y compris ce qui casse les consumers. | — |
| `*_TRANSITIVE` | Comme ci-dessus, mais vérifié par rapport à **toutes** les versions précédentes, pas seulement la dernière. | — | — |

**Le fonctionnement d'ensemble** :

```
          1. enregistre le schéma           ┌──────────────────┐   4. récupère le schéma n°1
      ┌────(ou retrouve son identifiant)───►│ Schema Registry  │◄──────(une seule fois, cache)─────┐
      │                                     │  sujet commandes-avro-value : v1 (id 1), v2 (id 2)   │
      │                                     └──────────────────┘                                   │
  Producer ── 2. octets : [0][id=1][données Avro] ──► topic commandes-avro ── 3. lit ──► Consumer ──┘
```

---

## Partie A — Commandes natives

> **Options des outils Avro.** Les outils `kafka-avro-console-*` de Confluent utilisent l'option `--property`. Avec une version de Kafka 4.2 ou plus récente, un avertissement peut signaler l'option comme dépréciée (son nouveau nom est `--reader-property` pour le producer et `--formatter-property` pour le consumer) : il est sans conséquence.

### Étape 1 — Le problème : Kafka accepte n'importe quoi

```bash
kafka-topics.sh --bootstrap-server $BS --create --topic commandes-sans-contrat --partitions 1 --replication-factor 3
kafka-console-producer.sh --bootstrap-server $BS --topic commandes-sans-contrat
```

Tapez ces trois messages, puis `Ctrl+C` :

```
{"id": 1, "client": "alice", "montant": 349.90}
{"id": "deux", "nom_client": "bruno", "prix": "cinquante-neuf"}
ceci n'est même pas du JSON
```

**Ce que vous devez observer** : Kafka accepte les trois. Un consumer qui attend `id` entier et `montant` décimal plantera sur le deuxième et le troisième message. Pire : si le producer change sa structure du jour au lendemain, rien ne l'en empêche. Il faut un **contrat**, vérifié **avant** l'écriture : c'est le rôle de Schema Registry.

### Étape 2 — Installer et démarrer Schema Registry

Schema Registry est distribué dans **Confluent Platform Community**, avec REST Proxy (atelier 7) et des outils Avro. On installe l'archive, sans toucher au cluster Kafka de l'atelier 1.

```bash
cd /tmp
wget https://packages.confluent.io/archive/8.4/confluent-community-8.4.0.tar.gz
tar -xzf confluent-community-8.4.0.tar.gz
mv confluent-8.4.0 ~/confluent
ls ~/confluent/bin | grep -E 'schema-registry|avro|kafka-rest'
cd ~/kafka-ateliers/KAFKA_PYTHON/atelier-06-schema-registry
```

- La version 8.4 de Confluent Platform correspond à Apache Kafka 4.4.
- L'archive contient aussi une copie de Kafka : on ne l'utilise pas. Les outils Confluent s'appellent sans `.sh` (`schema-registry-start`, `kafka-avro-console-producer`).

**Ce que vous devez voir** : `schema-registry-start`, `schema-registry-stop`, `kafka-avro-console-producer`, `kafka-avro-console-consumer`, `kafka-rest-start`…

> Script équivalent : `./scripts/01_installer_confluent.sh` (version réglable dans `scripts/env.sh`).

**La configuration** :

```bash
cat config/schema-registry.properties
```

| Réglage | Rôle |
| --- | --- |
| `listeners=http://localhost:8081` | L'adresse de l'API REST. |
| `kafkastore.bootstrap.servers` | Le cluster Kafka où sont stockés les schémas. |
| `kafkastore.topic=_schemas` | Le topic de stockage, **compacté** : il garde la dernière valeur de chaque clé (atelier 2). |
| `kafkastore.topic.replication.factor=3` | 3 copies : les schémas sont aussi précieux que les données. |
| `schema.compatibility.level=backward` | Le mode de compatibilité par défaut. |

**Démarrez Schema Registry** :

```bash
mkdir -p ~/kafka-logs/schema-registry
LOG_DIR=~/kafka-logs/schema-registry ~/confluent/bin/schema-registry-start -daemon $PWD/config/schema-registry.properties
sleep 10
curl -s $SR/subjects
```

**Ce que vous devez voir** : `[]`, une liste vide de sujets. Le registre est prêt.

> Script équivalent : `./scripts/02_demarrer_schema_registry.sh`

Regardez son topic de stockage :

```bash
kafka-topics.sh --bootstrap-server $BS --describe --topic _schemas
```

**Ce que vous devez voir** : 1 partition, RF = 3, et `cleanup.policy=compact`.

### Étape 3 — Enregistrer un schéma avec l'API REST

Lisez le premier schéma :

```bash
cat schemas/commande-v1.avsc
```

```json
{
  "type": "record",
  "name": "Commande",
  "namespace": "fr.formation.boutique",
  "fields": [
    {"name": "id",      "type": "int"},
    {"name": "client",  "type": "string"},
    {"name": "produit", "type": "string"},
    {"name": "montant", "type": "double"}
  ]
}
```

| Élément | Rôle |
| --- | --- |
| `"type": "record"` | Un enregistrement : un objet avec des champs nommés. |
| `name`, `namespace` | Le nom complet du type : `fr.formation.boutique.Commande`. |
| `fields` | La liste des champs, avec leur type : `int`, `long`, `double`, `string`, `boolean`… Le schéma peut aussi documenter chaque champ (`doc`). |

L'API attend un JSON de la forme `{"schema": "<le schéma, sous forme de texte>"}`. Le schéma doit donc être transformé en **chaîne de caractères** : `jq` le fait pour nous.

```bash
jq -n --rawfile s schemas/commande-v1.avsc '{schema: $s}' | \
  curl -s -X POST -H "Content-Type: application/vnd.schemaregistry.v1+json" \
  --data @- $SR/subjects/commandes-avro-value/versions
```

- `jq -n --rawfile s fichier '{schema: $s}'` lit le fichier comme du texte brut dans la variable `$s`, et construit le JSON attendu.
- `POST /subjects/<sujet>/versions` enregistre une nouvelle version du schéma pour ce sujet.
- Le sujet `commandes-avro-value` désigne les **valeurs** du topic `commandes-avro`.

**Ce que vous devez voir** : `{"id":1}`. C'est l'identifiant du schéma, unique dans tout le registre.

**Explorez le registre** :

```bash
curl -s $SR/subjects | jq                                          # les sujets
curl -s $SR/subjects/commandes-avro-value/versions | jq            # les versions du sujet
curl -s $SR/subjects/commandes-avro-value/versions/latest | jq     # la dernière version
curl -s $SR/schemas/ids/1 | jq -r .schema | jq                     # le schéma n°1
curl -s $SR/config | jq                                            # le mode global
```

**Ce que vous devez voir** : le sujet `commandes-avro-value`, la version `[1]`, puis le détail (`subject`, `version`, `id`, `schema`) et le mode `BACKWARD`.

Enregistrez **le même schéma une seconde fois** (relancez la commande `POST`) : vous obtenez à nouveau `{"id":1}`. Le registre reconnaît un schéma déjà connu et ne crée pas de nouvelle version.

### Étape 4 — Produire et consommer en Avro

**Le producer Avro** est une version du producer console qui convertit chaque ligne JSON tapée en binaire Avro, en suivant le schéma :

```bash
~/confluent/bin/kafka-avro-console-producer --bootstrap-server $BS --topic commandes-avro \
  --property schema.registry.url=$SR \
  --property value.schema="$(jq -c . schemas/commande-v1.avsc)"
```

- `schema.registry.url` : l'adresse du registre.
- `value.schema` : le schéma des valeurs. `jq -c .` écrit le schéma sur une seule ligne, et `$(...)` insère ce texte dans la commande.

Tapez ces lignes, une par une :

```
{"id": 1, "client": "alice", "produit": "Vélo de ville", "montant": 349.90}
{"id": 2, "client": "bruno", "produit": "Casque", "montant": 59.0}
```

Puis une ligne **invalide**, avec un `id` en texte :

```
{"id": "trois", "client": "chloe", "produit": "Antivol", "montant": 24.5}
```

**Ce que vous devez voir** : les deux premières lignes sont acceptées ; la troisième provoque une erreur de conversion (un entier était attendu), et le producer s'arrête. **Le message invalide n'a jamais atteint Kafka** : le contrat est vérifié avant l'écriture.

**Le consumer Avro** :

```bash
~/confluent/bin/kafka-avro-console-consumer --bootstrap-server $BS --topic commandes-avro --from-beginning \
  --property schema.registry.url=$SR --property print.schema.ids=true
```

**Ce que vous devez voir** : les deux commandes, affichées en JSON, chacune suivie de l'identifiant du schéma utilisé (`1`). Le consumer n'a reçu aucun schéma en paramètre : il l'a lu dans le registre, grâce à l'identifiant contenu dans le message. Laissez-le ouvert.

**Regardez les octets bruts** avec le consumer ordinaire et l'outil `xxd`, qui affiche des octets en hexadécimal :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-avro --from-beginning \
  --max-messages 1 | xxd | head -3
```

**Ce que vous devez voir** : une ligne qui commence par `00 00 00 00 01` (affichée `0000 0000 01` par `xxd`). C'est l'**octet magique** `00`, puis l'**identifiant du schéma** sur 4 octets : `00 00 00 01`, soit 1. Viennent ensuite les données Avro, sans aucun nom de champ : c'est pour cela qu'Avro est si compact.

### Étape 5 — Faire évoluer le schéma (évolution compatible)

L'équipe veut ajouter la **devise** du montant. Comparez les deux versions :

```bash
diff schemas/commande-v1.avsc schemas/commande-v2.avsc
```

Le nouveau champ a une **valeur par défaut** :

```json
{"name": "devise", "type": "string", "default": "EUR"}
```

**Testez la compatibilité** avant de produire quoi que ce soit :

```bash
jq -n --rawfile s schemas/commande-v2.avsc '{schema: $s}' | \
  curl -s -X POST -H "Content-Type: application/vnd.schemaregistry.v1+json" \
  --data @- $SR/compatibility/subjects/commandes-avro-value/versions/latest | jq
```

**Ce que vous devez voir** : `{"is_compatible": true}`. En mode `BACKWARD`, un consumer qui utilise la version 2 doit pouvoir lire les anciens messages : il lui suffira d'utiliser `"EUR"` pour la devise absente.

**Produisez avec la version 2** :

```bash
~/confluent/bin/kafka-avro-console-producer --bootstrap-server $BS --topic commandes-avro \
  --property schema.registry.url=$SR \
  --property value.schema="$(jq -c . schemas/commande-v2.avsc)"
```

```
{"id": 3, "client": "chloe", "produit": "Antivol", "montant": 24.5, "devise": "USD"}
```

**Ce que vous devez voir** :

- dans le consumer Avro resté ouvert, la commande 3 avec sa devise et l'identifiant de schéma `2` ;
- dans le registre, une deuxième version : `curl -s $SR/subjects/commandes-avro-value/versions` renvoie `[1,2]`.

Le producer a **enregistré automatiquement** la nouvelle version (comportement par défaut, `auto.register.schemas=true`), après vérification de sa compatibilité. Le topic contient maintenant des messages de deux versions, et le consumer les lit tous.

### Étape 6 — Une évolution incompatible

On veut maintenant ajouter la **ville** de livraison, obligatoire, **sans valeur par défaut** :

```bash
diff schemas/commande-v2.avsc schemas/commande-v3-incompatible.avsc
```

**Testez la compatibilité**, en demandant l'explication (`?verbose=true`) :

```bash
jq -n --rawfile s schemas/commande-v3-incompatible.avsc '{schema: $s}' | \
  curl -s -X POST -H "Content-Type: application/vnd.schemaregistry.v1+json" \
  --data @- "$SR/compatibility/subjects/commandes-avro-value/versions/latest?verbose=true" | jq
```

**Ce que vous devez voir** : `"is_compatible": false`, avec un message qui cite le champ `ville` et l'absence de valeur par défaut. Un consumer qui utilise ce schéma ne saurait pas quelle ville mettre pour les anciennes commandes.

**Essayez quand même de produire** avec ce schéma :

```bash
~/confluent/bin/kafka-avro-console-producer --bootstrap-server $BS --topic commandes-avro \
  --property schema.registry.url=$SR \
  --property value.schema="$(jq -c . schemas/commande-v3-incompatible.avsc)"
```

```
{"id": 4, "client": "dora", "produit": "Pompe", "montant": 15.0, "devise": "EUR", "ville": "Tunis"}
```

**Ce que vous devez voir** : une erreur indiquant que le schéma enregistré est **incompatible** avec une version précédente (code d'erreur HTTP `409`). Rien n'est écrit dans le topic : **le registre a protégé les consumers**.

**La correction** : rendre la ville facultative, avec une valeur par défaut `null`.

```bash
grep ville schemas/commande-v3-compatible.avsc
```

```json
{"name": "ville", "type": ["null", "string"], "default": null}
```

`["null", "string"]` est une **union** : la valeur est soit `null`, soit un texte. Testez ce schéma comme précédemment : il est compatible. Produisez avec lui, puis vérifiez que le sujet a 3 versions.

> **Retenez la règle** : en `BACKWARD`, tout **nouveau** champ doit avoir une **valeur par défaut**. Renommer un champ revient à en supprimer un et à en ajouter un autre : sans valeur par défaut, c'est incompatible. Avro permet de déclarer des `aliases` pour renommer proprement.

### Étape 7 — Les modes de compatibilité

```bash
curl -s $SR/config | jq                                    # le mode global
curl -s $SR/config/commandes-avro-value | jq               # le mode du sujet (erreur s'il n'en a pas)
```

Passez le sujet en mode `FULL` :

```bash
curl -s -X PUT -H "Content-Type: application/vnd.schemaregistry.v1+json" \
  --data '{"compatibility": "FULL"}' $SR/config/commandes-avro-value | jq
```

**Ce que vous devez voir** : `{"compatibility": "FULL"}`. Ce mode ne s'applique qu'à ce sujet ; les autres gardent le mode global.

**À vous** : en mode `FULL`, testez la compatibilité d'une version 4 qui **supprime** le champ `produit` (créez le fichier en copiant `commande-v3-compatible.avsc`). Est-elle acceptée ? Et si vous supprimez le champ `devise`, qui a une valeur par défaut ? Expliquez la différence à l'aide du tableau des modes.

Revenez au mode global :

```bash
curl -s -X DELETE $SR/config/commandes-avro-value | jq
```

`DELETE /config/<sujet>` supprime le réglage propre au sujet, qui reprend le mode global.

### Étape 8 — Kafka Connect et Debezium en Avro

À l'atelier 5, Debezium écrivait du JSON sans schéma. Branchons-le sur Schema Registry : chaque table aura son schéma, enregistré et versionné automatiquement.

**1. Rendez le convertisseur Avro disponible pour Kafka Connect**, puis redémarrez le worker :

```bash
./scripts/04_installer_convertisseur_avro.sh
../atelier-05-connect/scripts/05_arreter_connect.sh
../atelier-05-connect/scripts/04_demarrer_connect.sh
```

Le script copie les bibliothèques de sérialisation de Confluent (`share/java/kafka-serde-tools`) dans le dossier des plugins de Connect.

**2. Créez un second connecteur Debezium**, qui écrit en Avro :

```bash
cat connecteurs/postgres-cdc-avro.json
```

Par rapport au connecteur de l'atelier 5 :

| Réglage | Valeur | Pourquoi |
| --- | --- | --- |
| `topic.prefix` | `boutiqueavro` | Des topics séparés, pour comparer les deux formats. |
| `slot.name` | `debezium_boutique_avro` | **Un slot par connecteur.** |
| `key.converter`, `value.converter` | `io.confluent.connect.avro.AvroConverter` | Écrire en Avro, au lieu du JSON défini dans la configuration du worker. |
| `*.converter.schema.registry.url` | `http://localhost:8081` | L'adresse du registre. |

```bash
curl -s -X POST -H "Content-Type: application/json" \
  --data @connecteurs/postgres-cdc-avro.json localhost:8083/connectors | jq '.name'
sleep 10
curl -s localhost:8083/connectors/postgres-cdc-avro/status | jq '.tasks[0].state'
curl -s $SR/subjects | jq
```

**Ce que vous devez voir** : la tâche `RUNNING`, et deux nouveaux sujets : `boutiqueavro.public.commandes-key` et `boutiqueavro.public.commandes-value`. Debezium a déduit les schémas de la structure de la table.

**3. Lisez les événements** :

```bash
~/confluent/bin/kafka-avro-console-consumer --bootstrap-server $BS --topic boutiqueavro.public.commandes \
  --from-beginning --property schema.registry.url=$SR --property print.key=true
```

**Ce que vous devez voir** : les mêmes événements qu'à l'atelier 5 (`before`, `after`, `op`…), décodés depuis Avro. Dans Kafka, ces messages sont bien plus petits qu'en JSON : ils ne contiennent plus les noms des champs, seulement l'identifiant du schéma et les valeurs.

Regardez le schéma généré :

```bash
curl -s $SR/subjects/boutiqueavro.public.commandes-value/versions/latest | jq -r .schema | jq '.fields[] | .name'
```

**4. Faites évoluer la table** :

```bash
export PSQL_APP="host=localhost dbname=boutique user=boutique_app password=app_mdp"
psql "$PSQL_APP" -c "ALTER TABLE commandes ADD COLUMN ville VARCHAR(50);"
psql "$PSQL_APP" -c "INSERT INTO commandes (client, produit, montant, ville) VALUES ('kenza', 'Casque', 59.00, 'Tunis');"
curl -s $SR/subjects/boutiqueavro.public.commandes-value/versions | jq
```

**Ce que vous devez voir** : une **nouvelle version** du schéma (`[1,2]`), enregistrée automatiquement par Debezium : la colonne `ville`, qui accepte `NULL` en base, est devenue un champ facultatif, ce qui respecte le mode `BACKWARD`. L'événement de `kenza` arrive dans le consumer avec sa ville.

> Une modification de table **incompatible** (par exemple une nouvelle colonne `NOT NULL` sans valeur par défaut) serait refusée par le registre, et la tâche du connecteur passerait en `FAILED` : la base peut évoluer, mais le registre garde le dernier mot sur ce que reçoivent les consumers.

**5. Nettoyage** : supprimez ce connecteur **et son slot**.

```bash
curl -s -X DELETE localhost:8083/connectors/postgres-cdc-avro
sudo -u postgres psql -d boutique -c "SELECT pg_drop_replication_slot('debezium_boutique_avro');"
```

### Étape 9 — Supprimer un sujet

```bash
curl -s -X DELETE $SR/subjects/commandes-sans-contrat-value | jq       # n'existe pas : erreur 40401
curl -s -X DELETE $SR/subjects/boutiqueavro.public.commandes-key | jq  # suppression "douce"
curl -s $SR/subjects | jq
curl -s "$SR/subjects?deleted=true" | jq
```

- Une première suppression est **douce** (*soft delete*) : le sujet disparaît de la liste, mais reste visible avec `?deleted=true` et peut être restauré.
- `DELETE /subjects/<sujet>?permanent=true`, après une suppression douce, l'efface **définitivement**.

> **Attention** : supprimer un schéma encore utilisé rend les anciens messages **illisibles**, puisque le consumer ne retrouve plus le schéma correspondant à leur identifiant. En production, on ne supprime presque jamais un schéma.

### Récapitulatif des commandes natives

| Besoin | Commande |
| --- | --- |
| Démarrer Schema Registry | `LOG_DIR=... ~/confluent/bin/schema-registry-start -daemon config/schema-registry.properties` |
| Lister les sujets | `curl -s $SR/subjects` |
| Versions d'un sujet | `curl -s $SR/subjects/<sujet>/versions` |
| Dernière version | `curl -s $SR/subjects/<sujet>/versions/latest` |
| Schéma par identifiant | `curl -s $SR/schemas/ids/<id>` |
| Enregistrer un schéma | `jq -n --rawfile s <fichier> '{schema: $s}' \| curl -s -X POST -H "Content-Type: application/vnd.schemaregistry.v1+json" --data @- $SR/subjects/<sujet>/versions` |
| Tester la compatibilité | même envoi vers `$SR/compatibility/subjects/<sujet>/versions/latest?verbose=true` |
| Lire / changer le mode | `curl -s $SR/config` / `curl -s -X PUT --data '{"compatibility":"FULL"}' $SR/config/<sujet>` |
| Producer Avro | `~/confluent/bin/kafka-avro-console-producer --property schema.registry.url=$SR --property value.schema="$(jq -c . <fichier>)"` |
| Consumer Avro | `~/confluent/bin/kafka-avro-console-consumer --property schema.registry.url=$SR --property print.schema.ids=true` |
| Supprimer un sujet | `curl -s -X DELETE $SR/subjects/<sujet>` (puis `?permanent=true`) |

---

## Partie B — Code Python

Les outils console ont montré le principe ; le code montre comment une vraie application utilise Schema Registry : sans écrire elle-même un seul octet Avro, grâce aux **sérialiseurs** de la bibliothèque `confluent-kafka`.

### B.1 Les fichiers de l'atelier

Le fichier `requirements.txt` demande maintenant `confluent-kafka[avro]` : l'option `[avro]` installe aussi le client de Schema Registry et `fastavro`, la bibliothèque Avro utilisée par les sérialiseurs.

```bash
cd ~/kafka-ateliers/KAFKA_PYTHON
source .venv/bin/activate
pip install -r requirements.txt
cd atelier-06-schema-registry
```

| Fichier | Rôle |
| --- | --- |
| `gestion_schemas.py` | Liste les sujets et versions, teste la compatibilité d'un schéma, change le mode d'un sujet. |
| `producteur_avro.py` | Envoie des commandes au format Avro, avec le schéma de votre choix. |
| `consumer_avro.py` | Lit les commandes, quelle que soit la version de leur schéma. |

### B.2 Administrer les schémas : `gestion_schemas.py`

```python
client = SchemaRegistryClient({"url": "http://localhost:8081"})
client.get_subjects()                                        # GET /subjects
client.get_versions(sujet)                                   # GET /subjects/<sujet>/versions
client.get_latest_version(sujet)                             # GET .../versions/latest
client.test_compatibility(sujet, Schema(texte, schema_type="AVRO"), verbose=True)
client.set_compatibility(subject_name=sujet, level="FULL")   # PUT /config/<sujet>
```

| Notion | Explication |
| --- | --- |
| `SchemaRegistryClient` | Le client Python du registre. Il garde en mémoire les schémas déjà lus pour ne pas interroger le registre à chaque message. |
| `Schema(texte, schema_type="AVRO")` | Un schéma à comparer ou à enregistrer. Les types `PROTOBUF` et `JSON` existent aussi. |
| `RegisteredSchema` | Ce que renvoie `get_latest_version` : `version`, `schema_id`, `schema`. |

```bash
python gestion_schemas.py
python gestion_schemas.py tester schemas/commande-v3-incompatible.avsc
python gestion_schemas.py tester schemas/commande-v3-compatible.avsc
```

**Ce que vous devez voir** : la liste des sujets créés en partie A, avec leurs versions ; puis `INCOMPATIBLE` pour le premier fichier et `COMPATIBLE` pour le second, comme avec `curl` à l'étape 6.

### B.3 Produire en Avro : `producteur_avro.py`

```python
registre = SchemaRegistryClient({"url": "http://localhost:8081"})
serialiseur = AvroSerializer(registre, schema_texte, conf={"auto.register.schemas": True})

commande = {"id": 1, "client": "alice", "produit": "Casque", "montant": 59.0}
valeur = serialiseur(commande, SerializationContext("commandes-avro", MessageField.VALUE))
producer.produce("commandes-avro", key=..., value=valeur)
```

| Notion | Explication |
| --- | --- |
| `AvroSerializer` | Le sérialiseur Avro : il connaît le schéma et le registre. On lui donne un **dictionnaire** Python ; il renvoie les octets `[0][identifiant][données Avro]`. |
| `SerializationContext` | Indique le topic et s'il s'agit de la clé ou de la valeur : le sérialiseur en déduit le sujet (`commandes-avro-value`). |
| `auto.register.schemas` | `True` par défaut : le producer enregistre lui-même un nouveau schéma. En production, on le met souvent à `False` : les schémas sont enregistrés par l'équipe ou par la chaîne de déploiement, et un producer ne peut pas imposer un nouveau schéma. |
| Sérialisation avant l'envoi | En Python, on sérialise soi-même avant `produce()`. Les erreurs arrivent donc à cette ligne : `SchemaRegistryError` si le registre refuse le schéma, `TypeError` ou `ValueError` si le dictionnaire ne respecte pas le schéma. |

Le programme affiche aussi la taille de chaque message et l'identifiant de schéma lu dans ses octets 1 à 4 : `int.from_bytes(valeur[1:5], "big")`.

**Le scénario** (deux terminaux) :

1. Terminal 1, le consumer (voir B.4) :
   ```bash
   python consumer_avro.py
   ```
2. Terminal 2, des commandes avec chaque version du schéma :
   ```bash
   python producteur_avro.py schemas/commande-v1.avsc 3
   python producteur_avro.py schemas/commande-v2.avsc 3
   python producteur_avro.py schemas/commande-v3-incompatible.avsc 3
   ```

**Ce que vous devez voir** :

- avec `v1` et `v2`, des commandes envoyées (une trentaine d'octets chacune), avec l'identifiant de schéma 1 puis 2, et le consumer qui les affiche ;
- avec `v3-incompatible`, `Schéma refusé par Schema Registry (HTTP 409)`, avec l'explication. Aucune commande n'est écrite.

### B.4 Consommer en Avro : `consumer_avro.py`

```python
deserialiseur = AvroDeserializer(registre)          # sans schéma : schéma d'écriture de chaque message
commande = deserialiseur(message.value(), SerializationContext(TOPIC, MessageField.VALUE))
devise = commande.get("devise", "(pas de devise)")
```

| Notion | Explication |
| --- | --- |
| `AvroDeserializer` | Lit l'identifiant de schéma dans le message, récupère le schéma dans le registre (une seule fois par identifiant), puis décode les données en dictionnaire. |
| Schéma d'écriture | Sans schéma fourni, chaque message est décodé avec **son** schéma d'écriture : un message v1 n'a pas de clé `devise`. D'où le `.get()`. |
| Schéma de lecture | Si l'on passe un schéma au désérialiseur (`AvroDeserializer(registre, schema_texte_v2)`), chaque message est décodé dans ce schéma : un message v1 reçoit `devise = "EUR"`, la valeur par défaut. C'est la compatibilité `BACKWARD` en action. |

### B.5 Exercices

1. Dans `producteur_avro.py`, oubliez volontairement le champ `client` dans `creer_commande`. Quelle erreur obtenez-vous, et à quel moment ?
2. Passez à `AvroDeserializer` le schéma de la version 2 (lu dans `schemas/commande-v2.avsc`), puis relancez `consumer_avro.py` avec un nouveau `group.id`. Quelle devise affichent maintenant les commandes écrites en v1 ?
3. Mettez `auto.register.schemas` à `False` et ajoutez `"use.latest.version": True`. Produisez avec `commande-v1.avsc` : quel schéma est utilisé ? Avec un schéma jamais enregistré : que se passe-t-il ?
4. Passez le sujet en mode `FORWARD` (`python gestion_schemas.py mode FORWARD`), puis testez `commande-v3-incompatible.avsc` : est-il compatible dans ce mode ? Pourquoi ?

---

## Option Docker

Schema Registry peut tourner dans un conteneur, à la place de l'installation de l'étape 2. Avec le cluster **natif** de l'atelier 1, le conteneur doit partager le réseau de la machine, car les brokers annoncent l'adresse `localhost` :

```bash
docker run -d --name schema-registry --network host \
  -e SCHEMA_REGISTRY_HOST_NAME=localhost \
  -e SCHEMA_REGISTRY_LISTENERS=http://localhost:8081 \
  -e SCHEMA_REGISTRY_KAFKASTORE_BOOTSTRAP_SERVERS=PLAINTEXT://localhost:9092,PLAINTEXT://localhost:9192,PLAINTEXT://localhost:9292 \
  confluentinc/cp-schema-registry:8.4.0

curl -s http://localhost:8081/subjects
```

- `--network host` : le conteneur utilise directement le réseau de la machine (Linux uniquement).
- Chaque variable `SCHEMA_REGISTRY_XXX_YYY` de l'image devient le réglage `xxx.yyy`.

Avec le cluster **Docker** de l'atelier 1, ajoutez plutôt un service au fichier `docker-compose.yml`, avec `SCHEMA_REGISTRY_KAFKASTORE_BOOTSTRAP_SERVERS: PLAINTEXT://kafka-1:19092,PLAINTEXT://kafka-2:19092,PLAINTEXT://kafka-3:19092` et le port `8081` publié.

Les outils `kafka-avro-console-*` sont aussi dans l'image : `docker exec -it schema-registry kafka-avro-console-consumer ...`.

---

## Erreurs fréquentes

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| `curl: (7) Failed to connect to localhost port 8081` | Schema Registry n'est pas démarré, ou démarre encore. | Attendez 10 à 20 secondes ; sinon lisez les journaux dans `~/kafka-logs/schema-registry/`. |
| Schema Registry s'arrête au démarrage | Le cluster Kafka n'est pas joignable, ou le topic `_schemas` ne peut pas être créé avec RF = 3. | Vérifiez que les 3 nœuds tournent. |
| Erreur `Unexpected character` ou `Invalid schema` à l'enregistrement | Le schéma n'a pas été envoyé comme une **chaîne** JSON. | Construisez le corps avec `jq -n --rawfile s fichier '{schema: $s}'`. |
| Le producer Avro console s'arrête sur une ligne | La ligne ne respecte pas le schéma (type, champ manquant) ou n'est pas du JSON. | Corrigez la ligne ; les champs avec une valeur par défaut peuvent être omis, pas les autres. |
| Erreur HTTP `409` à l'enregistrement : schéma incompatible | La nouvelle version ne respecte pas le mode de compatibilité du sujet. | Testez avec `?verbose=true`, ajoutez des valeurs par défaut, ou faites évoluer en plusieurs étapes. |
| Erreur `40401` : sujet introuvable | Faute dans le nom du sujet (attention au suffixe `-value` ou `-key`). | `curl -s $SR/subjects`. |
| Le consumer console affiche des caractères illisibles | Le topic est en Avro et le consumer ordinaire affiche les octets bruts. | Utilisez `kafka-avro-console-consumer`. |
| Erreur `Unknown magic byte!` | Le désérialiseur Avro lit un message qui n'a pas été écrit par un sérialiseur Avro (du JSON, par exemple). | Ne mélangez pas les formats dans un topic. |
| Connect : classe `io.confluent.connect.avro.AvroConverter` introuvable | Le convertisseur n'est pas dans `plugin.path`, ou le worker n'a pas été redémarré. | `./scripts/04_installer_convertisseur_avro.sh`, puis redémarrez le worker. |
| Maven : `kafka-avro-serializer` introuvable | Le dépôt de Confluent n'est pas déclaré. | Vérifiez la section `<repositories>` du `pom.xml` parent. |

---

## Résumé

- Kafka ne vérifie pas le contenu des messages : un **schéma** sert de **contrat** entre producers et consumers.
- **Schema Registry** stocke et versionne les schémas (dans le topic compacté `_schemas`) et **refuse** une version qui ne respecte pas le mode de compatibilité.
- Un message Avro contient `0` + l'**identifiant du schéma** (4 octets) + des données binaires compactes, sans le nom des champs.
- Les sérialiseurs **enregistrent** ou retrouvent le schéma ; les désérialiseurs le **récupèrent** grâce à l'identifiant, puis le gardent en cache.
- Par défaut, le mode est **`BACKWARD`** : tout nouveau champ doit avoir une **valeur par défaut** ; on met à jour les consumers en premier.
- Un message invalide ou un schéma incompatible est rejeté **avant** l'écriture dans Kafka.
- Kafka Connect s'y branche avec `AvroConverter` : Debezium enregistre et fait évoluer automatiquement le schéma de chaque table.

## Questions de vérification

1. Pourquoi les brokers Kafka ne vérifient-ils pas eux-mêmes le format des messages ?
2. Que contiennent les 5 premiers octets d'un message écrit avec le sérialiseur Avro de Confluent ?
3. En mode `BACKWARD`, ajouter un champ `ville` de type `string` sans valeur par défaut est refusé. Pourquoi ? Comment le rendre acceptable ?
4. Quel est le sujet du schéma des valeurs du topic `boutique.public.commandes`, avec la stratégie par défaut ?
5. En mode `BACKWARD`, faut-il d'abord déployer les nouveaux producers ou les nouveaux consumers ? Pourquoi ?

<details>
<summary>Réponses</summary>

1. Les brokers transmettent des octets sans les lire : c'est ce qui les rend si rapides (pas d'analyse, copie directe du disque vers le réseau). La vérification est faite par les clients, avec Schema Registry.
2. L'octet magique `0`, puis l'identifiant du schéma sur 4 octets.
3. Un consumer qui utilise le nouveau schéma ne saurait pas quelle valeur donner à `ville` dans les anciens messages. On le rend acceptable avec une valeur par défaut, par exemple `"type": ["null", "string"], "default": null`.
4. `boutique.public.commandes-value`.
5. Les consumers d'abord : en `BACKWARD`, le nouveau schéma sait lire les anciens messages, mais un ancien consumer n'est pas garanti de savoir lire les nouveaux.

</details>

## Bonus

### Bonus 1 — Une clé Avro

Le topic `commandes-avro` a des clés de type texte. Définissez un schéma Avro pour la clé (`{"type": "record", "name": "CleCommande", "fields": [{"name": "id", "type": "int"}]}`) et produisez avec `--property key.schema=...` et `--property parse.key=true`. Quel nouveau sujet apparaît dans le registre ?

### Bonus 2 — Protobuf et JSON Schema

Schema Registry gère aussi Protobuf et JSON Schema, avec les outils `kafka-protobuf-console-producer` et `kafka-json-schema-console-producer`. Écrivez le schéma de la commande en Protobuf :

```protobuf
syntax = "proto3";
message Commande {
  int32 id = 1;
  string client = 2;
  string produit = 3;
  double montant = 4;
}
```

Produisez quelques messages sur un nouveau topic, puis comparez : comment Protobuf gère-t-il l'ajout d'un champ ?

### Bonus 3 — Pour le projet Vélib

Le projet final envoie l'état des stations JCDecaux. Écrivez le schéma Avro `EtatStation` à partir d'une réponse de l'API (`number`, `contract_name`, `name`, `address`, `available_bikes`, `available_bike_stands`, `status`, `last_update`). Quels champs pourraient apparaître plus tard (l'API v3 distingue par exemple vélos mécaniques et électriques) ? Comment préparer le schéma pour qu'ils puissent être ajoutés sans casser les consumers ?

---

*Atelier suivant : **Atelier 7 — REST Proxy**.*

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur.*
