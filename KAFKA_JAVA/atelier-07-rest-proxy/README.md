# Atelier 7 — REST Proxy

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](../LICENCE.md)).

| Durée | Niveau | Chapitre du cours | Version Java |
| --- | --- | --- | --- |
| 1 h 30 (1 h de commandes + 30 min de code) | Intermédiaire | Chapitre 6 : REST Proxy, accès à Kafka en HTTP | Java 17 · HttpClient du JDK · Jackson |

## Objectifs

À la fin de cet atelier, vous saurez :

1. Dire **quand** utiliser REST Proxy plutôt qu'une bibliothèque cliente Kafka, et quand l'éviter.
2. Démarrer REST Proxy et explorer le cluster avec son **API v3** : brokers, topics, configurations, groupes.
3. **Créer un topic** et **produire** des messages JSON et Avro avec de simples requêtes HTTP.
4. **Consommer** avec l'**API v2** : créer une instance de consumer, l'abonner, lire, valider les offsets, la supprimer.
5. Suivre le **lag** d'un groupe de consumers en HTTP.
6. Écrire une application Java qui produit et consomme **sans aucune bibliothèque Kafka**.

## Prérequis

- **Ateliers 1 à 4 terminés** : cluster démarré.
- **Atelier 6** : Confluent Community installé dans `~/confluent` ; Schema Registry démarré pour l'étape 5.
- L'outil `jq`, déjà utilisé aux ateliers 5 et 6.
- Dans chaque terminal :

  ```bash
  export BS=localhost:9092,localhost:9192,localhost:9292
  export RP=http://localhost:8082
  export SR=http://localhost:8081
  cd ~/kafka-ateliers/KAFKA_JAVA/atelier-07-rest-proxy
  ```

  `$RP` est l'adresse de REST Proxy.

**Contenu du dossier** :

| Dossier | Contenu |
| --- | --- |
| [`scripts/`](scripts/) | Démarrage et arrêt de REST Proxy, nettoyage. |
| [`config/`](config/) | La configuration de REST Proxy. |

## Déroulé

| Partie | Contenu | Durée |
| --- | --- | --- |
| Notions | REST Proxy, API v2 et v3, instances de consumer | 10 min |
| Partie A | Commandes natives, en 8 étapes | 50 min |
| Partie B | Code Java : administrer, produire et consommer en HTTP | 30 min |
| Fin | Erreurs fréquentes, résumé, questions, bonus | — |

---

## Les notions à connaître

| Notion | Explication |
| --- | --- |
| **REST Proxy** | Un serveur HTTP placé devant Kafka. Il reçoit des requêtes HTTP et les traduit en appels Kafka, avec ses propres producers et consumers. Il fait partie de Confluent Community, comme Schema Registry. |
| **API REST** | Une interface où chaque ressource a une URL (`/topics/commandes`) et où l'action est donnée par la méthode HTTP : `GET` lire, `POST` créer ou envoyer, `PUT` modifier, `DELETE` supprimer. |
| **Pourquoi l'utiliser** | Pour les programmes qui ne peuvent pas utiliser une bibliothèque Kafka : scripts shell, applications web, objets connectés, langages sans bon client Kafka, réseaux où seul le HTTP est ouvert. |
| **Pourquoi l'éviter** | Chaque message passe par HTTP puis par REST Proxy : c'est plus lent, et REST Proxy devient un serveur de plus à faire tourner et à sécuriser. Pour une application à fort débit, une bibliothèque cliente est préférable. |
| **API v3** | L'API récente : administration (cluster, brokers, topics, configurations, groupes, lag) et production de messages. Toutes ses URL commencent par `/v3/clusters/{identifiant du cluster}`. Type de contenu : `application/json`. |
| **API v2** | L'API historique. On l'utilise ici pour **consommer**, car la v3 de REST Proxy ne propose pas de consumers. Ses types de contenu sont spécifiques : `application/vnd.kafka.v2+json`. |
| **Instance de consumer** | Avec l'API v2, le consumer ne tourne pas dans votre programme : il est créé **dans REST Proxy**, qui le garde en mémoire. Votre programme le pilote par HTTP. Une instance inutilisée pendant 5 minutes est supprimée. |
| **Format** | La façon dont REST Proxy convertit les octets des messages : `json`, `avro` (avec Schema Registry), `binary` (octets encodés en base64), `protobuf`, `jsonschema`. Avec l'API v2, le format s'applique à la **clé et à la valeur**. |
| **`error_code`** | Le code d'erreur de REST Proxy, renvoyé dans le corps des réponses (par exemple `40403` : ressource introuvable). Avec l'API v3, une production peut répondre `HTTP 200` alors que le message a échoué : il faut toujours lire `error_code`. |

**Le fonctionnement d'ensemble** :

```
  curl, script, appli web ──HTTP──►┌────────────┐── protocole Kafka ──►┌───────────────────┐
  (aucune bibliothèque Kafka)      │ REST Proxy │   (ses producers,    │ Cluster Kafka     │
                          ◄──HTTP──│   :8082    │◄── consumers, admin)─│ 3 nœuds           │
                                   └─────┬──────┘                      └───────────────────┘
                                         │ schémas Avro
                                   ┌─────▼──────────┐
                                   │Schema Registry │
                                   └────────────────┘
```

Pour Kafka, le client est **REST Proxy**, pas votre programme : c'est lui qui apparaît comme membre des groupes de consumers.

---

## Partie A — Commandes natives

Dans cette partie, toutes les commandes sont des requêtes HTTP envoyées avec `curl`. Les options utilisées :

| Option de `curl` | Rôle |
| --- | --- |
| `-s` | Mode silencieux : sans barre de progression. |
| `-X POST` (ou `PUT`, `DELETE`) | La méthode HTTP. Sans `-X`, c'est un `GET`. |
| `-H "Content-Type: ..."` | Le type du corps envoyé. |
| `-H "Accept: ..."` | Le type de réponse attendu. |
| `--data '...'` | Le corps de la requête. |
| `-w '%{http_code}\n'` | Affiche le code HTTP de la réponse. |

Les réponses sont passées à `jq` pour être lisibles.

### Étape 1 — Démarrer REST Proxy

```bash
cat config/kafka-rest.properties
```

| Réglage | Rôle |
| --- | --- |
| `listeners=http://localhost:8082` | L'adresse de l'API HTTP. |
| `host.name=localhost` | Le nom utilisé dans les URL renvoyées par REST Proxy. |
| `bootstrap.servers` | Le cluster Kafka de l'atelier 1. |
| `schema.registry.url` | Schema Registry, pour le format Avro (étape 5). |
| `consumer.request.timeout.ms` | Durée maximale d'attente d'une lecture de l'API v2. |
| `consumer.instance.timeout.ms` | Une instance de consumer inutilisée pendant ce délai est supprimée. |

```bash
mkdir -p ~/kafka-logs/rest-proxy
LOG_DIR=~/kafka-logs/rest-proxy ~/confluent/bin/kafka-rest-start -daemon $PWD/config/kafka-rest.properties
sleep 10
curl -s $RP/v3/clusters | jq
```

**Ce que vous devez voir** : un objet JSON avec un tableau `data` qui contient un seul cluster, avec son `cluster_id`. C'est le même identifiant que celui choisi à l'atelier 1 pour formater les nœuds.

> Script équivalent : `./scripts/01_demarrer_rest_proxy.sh`

Toutes les URL de l'API v3 contiennent cet identifiant. Gardez-le dans une variable :

```bash
export CID=$(curl -s $RP/v3/clusters | jq -r '.data[0].cluster_id')
echo $CID
```

`jq -r` affiche le texte sans guillemets.

### Étape 2 — Explorer le cluster avec l'API v3

```bash
curl -s $RP/v3/clusters/$CID/brokers | jq '.data[] | {broker_id, host, port}'
curl -s $RP/v3/clusters/$CID/topics | jq -r '.data[] | "\(.topic_name)  partitions=\(.partitions_count)  RF=\(.replication_factor)"'
```

- `.data[]` parcourt le tableau des résultats.
- `{broker_id, host, port}` ne garde que ces trois champs.
- `"\(.champ)"` insère un champ dans un texte.

**Ce que vous devez voir** : les 3 brokers (ports 9092, 9192, 9292), puis la liste des topics créés dans les ateliers précédents, dont `__consumer_offsets` et `_schemas`.

Le détail d'un topic, ses partitions et sa configuration :

```bash
curl -s $RP/v3/clusters/$CID/topics/commandes-avro | jq '{topic_name, partitions_count, replication_factor}'
curl -s $RP/v3/clusters/$CID/topics/commandes-avro/partitions | jq '.data[] | {partition_id}'
curl -s $RP/v3/clusters/$CID/topics/commandes-avro/configs | jq -r '.data[] | "\(.name) = \(.value)"' | grep -E 'retention.ms|cleanup.policy|min.insync'
```

Comparez avec l'outil natif :

```bash
kafka-topics.sh --bootstrap-server $BS --describe --topic commandes-avro
```

**Ce que vous devez voir** : les mêmes informations. REST Proxy n'invente rien : il interroge le cluster avec un client d'administration, comme `kafka-topics.sh`.

Remarquez que les réponses contiennent des champs `related` et `self` : ce sont les URL des ressources liées (partitions, configurations…). On peut naviguer dans l'API de lien en lien.

### Étape 3 — Créer et configurer un topic

```bash
curl -s -X POST -H "Content-Type: application/json" \
  --data '{
    "topic_name": "commandes-rest",
    "partitions_count": 3,
    "replication_factor": 3,
    "configs": [ {"name": "min.insync.replicas", "value": "2"} ]
  }' \
  $RP/v3/clusters/$CID/topics | jq '{topic_name, partitions_count, replication_factor}'
```

**Ce que vous devez voir** : le topic créé, avec 3 partitions et RF = 3. Vérifiez avec `kafka-topics.sh --describe --topic commandes-rest`.

Relancez la même commande : vous obtenez une erreur `400`, avec `error_code` `40002` et un message indiquant que le topic existe déjà.

**Modifier une configuration** : passons la rétention à 1 jour (86 400 000 ms).

```bash
curl -s -X PUT -H "Content-Type: application/json" --data '{"value": "86400000"}' \
  -w '%{http_code}\n' $RP/v3/clusters/$CID/topics/commandes-rest/configs/retention.ms
kafka-configs.sh --bootstrap-server $BS --describe --entity-type topics --entity-name commandes-rest
```

**Ce que vous devez voir** : le code `204` (succès, sans contenu), puis `retention.ms=86400000` dans la configuration du topic.

### Étape 4 — Produire des messages JSON

```bash
curl -s -X POST -H "Content-Type: application/json" \
  --data '{
    "key":   {"type": "JSON", "data": "alice"},
    "value": {"type": "JSON", "data": {"id": 1, "client": "alice", "produit": "Vélo de ville", "montant": 349.90}}
  }' \
  $RP/v3/clusters/$CID/topics/commandes-rest/records | jq
```

| Élément | Rôle |
| --- | --- |
| `POST .../topics/<topic>/records` | Envoie un enregistrement dans le topic. |
| `"type": "JSON"` | La donnée est écrite en JSON. Autres types : `STRING` (texte brut), `BINARY` (octets en base64), ou un schéma Avro (étape 5). |
| `key` | Facultative. La clé `"alice"` est écrite en JSON : avec ses guillemets. |

**Ce que vous devez voir** : `"error_code": 200`, puis la partition (`partition_id`), l'offset et la taille de la clé et de la valeur. Le message est dans Kafka.

**La clé décide de la partition**, comme à l'atelier 2. Envoyez trois commandes de `bruno` :

```bash
for i in 2 3 4; do
  curl -s -X POST -H "Content-Type: application/json" \
    --data "{\"key\": {\"type\": \"JSON\", \"data\": \"bruno\"}, \"value\": {\"type\": \"JSON\", \"data\": {\"id\": $i, \"client\": \"bruno\", \"produit\": \"Casque\", \"montant\": 59.0}}}" \
    $RP/v3/clusters/$CID/topics/commandes-rest/records | jq -c '{partition_id, offset}'
done
```

**Ce que vous devez voir** : les trois messages dans la **même** partition, avec des offsets qui se suivent.

**Plusieurs messages en une requête** : le corps peut contenir plusieurs enregistrements à la suite. REST Proxy renvoie une réponse par enregistrement.

```bash
curl -s -X POST -H "Content-Type: application/json" --data-binary @- \
  $RP/v3/clusters/$CID/topics/commandes-rest/records <<'EOF' | jq -c '{error_code, partition_id, offset}'
{"key": {"type": "JSON", "data": "chloe"}, "value": {"type": "JSON", "data": {"id": 5, "client": "chloe", "produit": "Antivol", "montant": 24.5}}}
{"key": {"type": "JSON", "data": "dora"},  "value": {"type": "JSON", "data": {"id": 6, "client": "dora",  "produit": "Pompe",   "montant": 15.0}}}
EOF
```

`--data-binary @-` lit le corps sur l'entrée standard, ici le texte entre `<<'EOF'` et `EOF`.

**Les messages sont des messages Kafka ordinaires.** Lisez-les avec l'outil natif :

```bash
kafka-console-consumer.sh --bootstrap-server $BS --topic commandes-rest --from-beginning \
  --formatter-property print.key=true --formatter-property print.partition=true --timeout-ms 5000
```

**Ce que vous devez voir** : les 6 commandes, avec leur clé entre guillemets (`"alice"`) et leur partition. Un programme qui utilise une bibliothèque Kafka lit sans problème ce qu'un script a envoyé en HTTP, et inversement.

**Un topic qui n'existe pas** :

```bash
curl -s -X POST -H "Content-Type: application/json" -w '\nHTTP %{http_code}\n' \
  --data '{"value": {"type": "JSON", "data": {"id": 99}}}' \
  $RP/v3/clusters/$CID/topics/topic-inexistant/records
```

**Ce que vous devez voir** : une erreur `404`, avec un message indiquant que le topic est introuvable. Contrairement à un producer Kafka, REST Proxy ne crée pas le topic.

### Étape 5 — Produire en Avro, avec Schema Registry

Vérifiez que Schema Registry tourne (`curl -s $SR/subjects`), puis récupérez l'**identifiant** de la version 1 du schéma de l'atelier 6 :

```bash
export ID_V1=$(curl -s $SR/subjects/commandes-avro-value/versions/1 | jq .id)
echo $ID_V1
```

Envoyez une commande en Avro, en indiquant ce schéma :

```bash
curl -s -X POST -H "Content-Type: application/json" \
  --data "{\"value\": {\"schema_id\": $ID_V1, \"data\": {\"id\": 20, \"client\": \"emile\", \"produit\": \"Casque\", \"montant\": 59.0}}}" \
  $RP/v3/clusters/$CID/topics/commandes-avro/records | jq '{error_code, partition_id, offset}'
```

- `schema_id` : REST Proxy récupère ce schéma dans Schema Registry, vérifie la donnée et l'écrit en binaire Avro, avec l'identifiant au début du message (atelier 6, étape 4).
- On peut aussi désigner le schéma par sa version (`schema_version`), ou ne rien préciser : REST Proxy utilise alors la dernière version du sujet.

Lisez le message avec l'outil Avro de l'atelier 6 :

```bash
~/confluent/bin/kafka-avro-console-consumer --bootstrap-server $BS --topic commandes-avro \
  --property schema.registry.url=$SR --property print.schema.ids=true --from-beginning --timeout-ms 10000 | tail -2
```

**Ce que vous devez voir** : la commande 20 d'`emile`, avec l'identifiant du schéma v1.

**Une donnée qui ne respecte pas le schéma** (montant en texte) :

```bash
curl -s -X POST -H "Content-Type: application/json" -w '\nHTTP %{http_code}\n' \
  --data "{\"value\": {\"schema_id\": $ID_V1, \"data\": {\"id\": 21, \"client\": \"emile\", \"produit\": \"Casque\", \"montant\": \"cher\"}}}" \
  $RP/v3/clusters/$CID/topics/commandes-avro/records
```

**Ce que vous devez voir** : un `error_code` différent de `200` et un message d'erreur de conversion. Selon la version, le code HTTP peut être `200` ou une erreur `4xx` : **lisez toujours `error_code`**. Rien n'est écrit dans le topic.

### Étape 6 — Consommer avec l'API v2

Consommer en HTTP se fait en 5 requêtes. Toutes utilisent le type de contenu de l'API v2 :

```bash
export V2="Content-Type: application/vnd.kafka.v2+json"
```

**1. Créer une instance de consumer** nommée `c1`, dans le groupe `rest-groupe` :

```bash
curl -s -X POST -H "$V2" \
  --data '{"name": "c1", "format": "json", "auto.offset.reset": "earliest", "auto.commit.enable": "false"}' \
  $RP/consumers/rest-groupe | jq
```

| Champ | Rôle |
| --- | --- |
| `name` | Le nom de l'instance dans le groupe. |
| `format` | `json` : les clés et valeurs sont décodées comme du JSON. |
| `auto.offset.reset` | Sans offset validé, commencer au début (atelier 4). |
| `auto.commit.enable` | `false` : nous validerons les offsets nous-mêmes. |

**Ce que vous devez voir** : `instance_id` et `base_uri`, l'URL de l'instance : `http://localhost:8082/consumers/rest-groupe/instances/c1`. Le consumer existe maintenant **dans REST Proxy**.

**2. L'abonner au topic** :

```bash
curl -s -X POST -H "$V2" --data '{"topics": ["commandes-rest"]}' -w '%{http_code}\n' \
  $RP/consumers/rest-groupe/instances/c1/subscription
```

**Ce que vous devez voir** : `204`.

**3. Lire les messages** :

```bash
curl -s -H "Accept: application/vnd.kafka.json.v2+json" \
  $RP/consumers/rest-groupe/instances/c1/records | jq -c '.[] | {partition, offset, key, value}'
```

L'en-tête `Accept` indique le format des messages attendus : `json`, comme à la création de l'instance.

**Ce que vous devez voir** : souvent **rien** au premier appel. Le consumer est en train de rejoindre le groupe et de recevoir ses partitions (atelier 4). **Relancez la commande** : les 6 commandes apparaissent, avec leur partition et leur offset.

**4. Valider les offsets** : un corps vide valide tout ce que l'instance a déjà lu.

```bash
curl -s -X POST -H "$V2" -w '%{http_code}\n' $RP/consumers/rest-groupe/instances/c1/offsets
```

Vérifiez avec l'outil natif :

```bash
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group rest-groupe
```

**Ce que vous devez voir** : le groupe `rest-groupe`, avec `CURRENT-OFFSET` égal à `LOG-END-OFFSET` et un `LAG` de 0. Dans la colonne `HOST`, l'adresse de **REST Proxy** (`/127.0.0.1`) : pour Kafka, c'est lui le consumer.

**5. Supprimer l'instance** :

```bash
curl -s -X DELETE -H "$V2" -w '%{http_code}\n' $RP/consumers/rest-groupe/instances/c1
```

**Ce que vous devez voir** : `204`. Sans cette étape, l'instance resterait dans REST Proxy jusqu'à son expiration (5 minutes), en gardant ses partitions : les autres membres du groupe n'y auraient pas accès pendant ce temps.

> **Retenez** : une instance de consumer est liée à **un** serveur REST Proxy. Si plusieurs REST Proxy sont placés derrière un répartiteur de charge, toutes les requêtes d'une instance doivent arriver sur le même serveur.

### Étape 7 — Deux instances dans le même groupe

Le principe de l'atelier 4 s'applique : dans un groupe, chaque partition est lue par une seule instance.

Créez deux instances, `c1` et `c2`, et abonnez-les :

```bash
for c in c1 c2; do
  curl -s -X POST -H "$V2" --data "{\"name\": \"$c\", \"format\": \"json\", \"auto.offset.reset\": \"earliest\"}" \
    $RP/consumers/rest-groupe-partage > /dev/null
  curl -s -X POST -H "$V2" --data '{"topics": ["commandes-rest"]}' \
    $RP/consumers/rest-groupe-partage/instances/$c/subscription
done
```

Faites lire chaque instance deux ou trois fois, pour qu'elles rejoignent le groupe :

```bash
for essai in 1 2 3; do
  for c in c1 c2; do
    echo "--- $c"
    curl -s -H "Accept: application/vnd.kafka.json.v2+json" \
      $RP/consumers/rest-groupe-partage/instances/$c/records | jq -c '.[] | {partition, offset}'
  done
done
```

Regardez les affectations :

```bash
curl -s -H "Accept: application/vnd.kafka.v2+json" $RP/consumers/rest-groupe-partage/instances/c1/assignments | jq -c
curl -s -H "Accept: application/vnd.kafka.v2+json" $RP/consumers/rest-groupe-partage/instances/c2/assignments | jq -c
kafka-consumer-groups.sh --bootstrap-server $BS --describe --group rest-groupe-partage --members
```

**Ce que vous devez voir** : les 3 partitions réparties entre `c1` et `c2` (par exemple 2 et 1), jamais la même partition pour les deux. Les deux membres ont le même `HOST` : REST Proxy.

Supprimez les deux instances :

```bash
for c in c1 c2; do curl -s -X DELETE -H "$V2" $RP/consumers/rest-groupe-partage/instances/$c; done
```

### Étape 8 — Suivre les groupes et le lag

L'API v3 permet de surveiller les groupes, comme `kafka-consumer-groups.sh`. Produisez d'abord 3 nouveaux messages (reprenez la boucle de l'étape 4) : le groupe `rest-groupe` ne les a pas encore lus.

```bash
curl -s $RP/v3/clusters/$CID/consumer-groups | jq -r '.data[] | "\(.consumer_group_id)  \(.state)"'
curl -s $RP/v3/clusters/$CID/consumer-groups/rest-groupe/lag-summary | jq '{max_lag, total_lag, max_lag_topic_name, max_lag_partition_id}'
curl -s $RP/v3/clusters/$CID/consumer-groups/rest-groupe/lags | jq -c '.data[] | {topic_name, partition_id, current_offset, log_end_offset, lag}'
```

**Ce que vous devez voir** : tous les groupes des ateliers précédents ; pour `rest-groupe`, un lag total de 3, concentré sur la partition de `bruno`. Le lag sera le sujet de l'atelier 9 (monitoring).

> Le groupe `rest-groupe` n'a plus de membre (`EMPTY`) depuis la suppression de `c1`. Si votre version de REST Proxy ne renvoie pas de lag pour un groupe vide, recréez l'instance `c1` et abonnez-la (étape 6), sans lire, puis relancez ces requêtes.

**Nettoyage** :

```bash
curl -s -X DELETE -w '%{http_code}\n' $RP/v3/clusters/$CID/topics/commandes-rest
```

Supprimez le topic seulement **après** la partie B, qui l'utilise. Le script `./scripts/03_nettoyer.sh` supprime le topic et les groupes de l'atelier.

### Récapitulatif des commandes natives

| Besoin | Requête |
| --- | --- |
| Démarrer REST Proxy | `LOG_DIR=... ~/confluent/bin/kafka-rest-start -daemon config/kafka-rest.properties` |
| Identifiant du cluster | `curl -s $RP/v3/clusters \| jq -r '.data[0].cluster_id'` |
| Brokers, topics | `GET /v3/clusters/$CID/brokers`, `GET /v3/clusters/$CID/topics` |
| Configuration d'un topic | `GET .../topics/<topic>/configs` ; `PUT .../configs/<nom>` avec `{"value": "..."}` |
| Créer un topic | `POST /v3/clusters/$CID/topics` avec `topic_name`, `partitions_count`, `replication_factor` |
| Produire | `POST .../topics/<topic>/records` avec `{"key": {...}, "value": {"type": "JSON", "data": ...}}` |
| Produire en Avro | idem, avec `"value": {"schema_id": <id>, "data": ...}` |
| Créer un consumer | `POST /consumers/<groupe>` (type `application/vnd.kafka.v2+json`) |
| S'abonner | `POST /consumers/<groupe>/instances/<nom>/subscription` |
| Lire | `GET .../records` avec `Accept: application/vnd.kafka.json.v2+json` |
| Valider les offsets | `POST .../offsets` (corps vide : tout ce qui a été lu) |
| Supprimer le consumer | `DELETE /consumers/<groupe>/instances/<nom>` |
| Lag d'un groupe | `GET /v3/clusters/$CID/consumer-groups/<groupe>/lag-summary` (ou `/lags`) |
| Supprimer un topic | `DELETE /v3/clusters/$CID/topics/<topic>` |

---

## Partie B — Code Java

L'application de cette partie produit et consomme des messages Kafka **sans la bibliothèque `kafka-clients`** : elle n'utilise que le client HTTP du JDK (`java.net.http.HttpClient`) et Jackson pour le JSON. C'est la situation d'une application qui ne peut ou ne veut pas embarquer de client Kafka.

### B.1 Le module de l'atelier

```bash
cd ~/kafka-ateliers/KAFKA_JAVA
mvn -q -pl atelier-07-rest-proxy compile
```

Regardez le `pom.xml` du module : sa seule dépendance est `jackson-databind`.

| Fichier | Rôle |
| --- | --- |
| `ClientRest.java` | Un petit client HTTP pour REST Proxy : envoie une requête, convertit le corps en JSON, transforme les réponses en erreur `ErreurRest` (code HTTP et `error_code`). |
| `AdminRest.java` | Administration avec l'API v3 : cluster, brokers, topics, groupes et lag ; création et suppression de topic. |
| `ProducteurRest.java` | Envoie des commandes JSON avec l'API v3. |
| `ConsumerRest.java` | Consomme avec l'API v2 : le cycle complet d'une instance de consumer. |

### B.2 Le client HTTP : `ClientRest.java`

```java
HttpRequest.Builder requete = HttpRequest.newBuilder(URI.create(base + chemin));
requete.header("Content-Type", typeContenu);
requete.method(methode, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(corps)));
HttpResponse<String> reponse = http.send(requete.build(), HttpResponse.BodyHandlers.ofString());
```

| Notion | Explication |
| --- | --- |
| `HttpClient` | Le client HTTP fourni avec Java depuis la version 11. Un seul objet suffit pour toute l'application. |
| `BodyPublishers.ofString(...)` | Le corps de la requête, ici le JSON produit par Jackson à partir d'une `Map`. |
| `ObjectMapper.writeValueAsString` / `readTree` | Jackson convertit un objet Java en texte JSON, et un texte JSON en arbre (`JsonNode`) que l'on parcourt avec `path("champ")`. |
| `ErreurRest` | Levée pour toute réponse `4xx` ou `5xx`, avec le code HTTP (`statut`) et le code de REST Proxy (`code`, par exemple `40902`). |

### B.3 Administrer : `AdminRest.java`

```bash
mvn -q -pl atelier-07-rest-proxy exec:java
mvn -q -pl atelier-07-rest-proxy exec:java -Dexec.args="creer commandes-rest 3"
```

**Ce que vous devez voir** : l'identifiant du cluster, les 3 brokers, les topics (sans les topics internes), puis les groupes avec leur état et leur lag. La création de `commandes-rest` échoue s'il existe déjà (`code 40002`) : c'est attendu si vous avez fait la partie A.

### B.4 Produire : `ProducteurRest.java`

```java
Map<String, Object> enregistrement = Map.of(
        "key", Map.of("type", "JSON", "data", client),
        "value", Map.of("type", "JSON", "data", commande));
JsonNode r = rest.post("/v3/clusters/" + cid + "/topics/" + topic + "/records", enregistrement);
if (r.path("error_code").asInt(200) != 200) { ... }   // échec, malgré HTTP 200
```

```bash
mvn -q -pl atelier-07-rest-proxy exec:java \
    -Dexec.mainClass=fr.formation.kafka.atelier07.ProducteurRest -Dexec.args="10"
```

**Ce que vous devez voir** : 10 commandes, chacune avec sa partition et son offset ; les commandes d'un même client vont toujours dans la même partition. Puis la répartition par partition.

Essayez avec un topic qui n'existe pas (`-Dexec.args="1 topic-inexistant"`) : `Requête refusée : HTTP 404`.

**Comparez** avec le producer de l'atelier 3 : une requête HTTP par message, et une réponse attendue à chaque fois. Pas de lots, pas de `linger.ms` : c'est simple, mais beaucoup plus lent. Pour gagner du débit, on peut envoyer plusieurs enregistrements dans une même requête (étape 4).

### B.5 Consommer : `ConsumerRest.java`

```java
rest.appeler("POST", "/consumers/" + GROUPE, Map.of("name", nom, "format", "json", ...), V2, null);
rest.appeler("POST", instance + "/subscription", Map.of("topics", List.of(TOPIC)), V2, null);
while (actif) {
    JsonNode messages = rest.appeler("GET", instance + "/records?timeout=3000", null, null, V2_JSON);
    ...
    rest.appeler("POST", instance + "/offsets", Map.of(), V2, null);   // valider après traitement
}
rest.appeler("DELETE", instance, null, V2, null);                        // dans finally
```

| Notion | Explication |
| --- | --- |
| `records?timeout=3000` | REST Proxy attend jusqu'à 3 secondes qu'il y ait des messages, dans la limite de `consumer.request.timeout.ms`. |
| Validation après traitement | Comme à l'atelier 4 : on valide seulement les messages affichés. En cas d'arrêt brutal, les messages non validés seront relus. |
| `finally` et crochet d'arrêt | `Ctrl+C` déclenche le crochet d'arrêt (*shutdown hook*), qui arrête la boucle ; le bloc `finally` supprime alors l'instance dans REST Proxy. |

**Le scénario** (trois terminaux) :

1. Terminaux 1 et 2, deux consumers du même groupe :
   ```bash
   mvn -q -pl atelier-07-rest-proxy exec:java -Dexec.mainClass=fr.formation.kafka.atelier07.ConsumerRest -Dexec.args="java-1"
   mvn -q -pl atelier-07-rest-proxy exec:java -Dexec.mainClass=fr.formation.kafka.atelier07.ConsumerRest -Dexec.args="java-2"
   ```
2. Terminal 3, des commandes :
   ```bash
   mvn -q -pl atelier-07-rest-proxy exec:java -Dexec.mainClass=fr.formation.kafka.atelier07.ProducteurRest -Dexec.args="20"
   ```
3. Arrêtez `java-1` avec `Ctrl+C`, puis produisez à nouveau.

**Ce que vous devez voir** : les partitions partagées entre `java-1` et `java-2`, puis, après l'arrêt de `java-1`, toutes les commandes reçues par `java-2`. Lancez `AdminRest` : le groupe `rest-groupe-java` a un lag de 0.

**À vous** : arrêtez un consumer avec `kill -9` (sans `Ctrl+C`). Combien de temps les autres attendent-ils ses partitions ? Pourquoi ? (Indice : `consumer.instance.timeout.ms`.)

### B.6 Exercices

1. Ajoutez à `AdminRest` une commande `config <topic> <nom> <valeur>` qui modifie une configuration de topic (`PUT .../configs/<nom>`).
2. Modifiez `ProducteurRest` pour envoyer les commandes **par lots de 5** dans une seule requête : le corps contient 5 objets JSON à la suite, et la réponse contient 5 résultats, un objet JSON par ligne, à lire ligne par ligne (`appeler` ne convient donc pas). Mesurez le temps pour 100 commandes, avec et sans lots.
3. Ajoutez à `ConsumerRest` une option `--debut`, qui replace l'instance au début de ses partitions : `POST .../positions/beginning` avec `{"partitions": [{"topic": "commandes-rest", "partition": 0}, ...]}`.

---

## Option Docker

REST Proxy peut tourner dans un conteneur, à la place de `kafka-rest-start`. Avec le cluster **natif** de l'atelier 1, le conteneur partage le réseau de la machine :

```bash
docker run -d --name rest-proxy --network host \
  -e KAFKA_REST_HOST_NAME=localhost \
  -e KAFKA_REST_LISTENERS=http://localhost:8082 \
  -e KAFKA_REST_BOOTSTRAP_SERVERS=PLAINTEXT://localhost:9092,PLAINTEXT://localhost:9192,PLAINTEXT://localhost:9292 \
  -e KAFKA_REST_SCHEMA_REGISTRY_URL=http://localhost:8081 \
  confluentinc/cp-kafka-rest:8.4.0

curl -s http://localhost:8082/v3/clusters | jq
```

Chaque variable `KAFKA_REST_XXX_YYY` de l'image devient le réglage `xxx.yyy`. Avec le cluster **Docker** de l'atelier 1, ajoutez plutôt un service au fichier `docker-compose.yml`, avec `KAFKA_REST_BOOTSTRAP_SERVERS: PLAINTEXT://kafka-1:19092,PLAINTEXT://kafka-2:19092,PLAINTEXT://kafka-3:19092` et le port `8082` publié.

---

## Erreurs fréquentes

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| `curl: (7) Failed to connect to localhost port 8082` | REST Proxy n'est pas démarré, ou démarre encore. | Attendez 10 à 20 secondes ; sinon lisez les journaux dans `~/kafka-logs/rest-proxy/`. |
| `415 Unsupported Media Type` | En-tête `Content-Type` absent ou incorrect. | `application/json` pour l'API v3, `application/vnd.kafka.v2+json` pour l'API v2. |
| `406 Not Acceptable` sur `GET .../records` | L'en-tête `Accept` ne correspond pas au format de l'instance. | Instance `json` : `Accept: application/vnd.kafka.json.v2+json`. |
| La lecture renvoie toujours `[]` | Le consumer rejoint encore le groupe, ou tout a déjà été lu et validé. | Relancez la lecture ; vérifiez le lag avec `kafka-consumer-groups.sh --describe`. |
| Erreur `40403` : instance de consumer introuvable | L'instance a expiré (5 minutes sans requête), ou REST Proxy a redémarré. | Recréez l'instance et abonnez-la à nouveau. |
| Erreur `40902` à la création d'une instance | Une instance de ce nom existe déjà dans le groupe. | Choisissez un autre nom, ou supprimez l'ancienne instance. |
| Erreur de désérialisation JSON à la lecture | Les messages du topic ne sont pas du JSON (par exemple une clé en texte brut, envoyée en `STRING`). | Produisez clé et valeur en `JSON`, ou créez l'instance avec `"format": "binary"`. |
| HTTP `200` mais message absent du topic | Échec d'un enregistrement, signalé seulement dans `error_code`. | Lisez toujours `error_code` dans chaque réponse de production. |
| Erreur `404` en produisant | Le topic n'existe pas : REST Proxy ne le crée pas. | Créez le topic d'abord (étape 3). |
| Les partitions d'un consumer arrêté restent bloquées | L'instance n'a pas été supprimée (`kill -9`, programme planté). | Supprimez-la avec `DELETE`, ou attendez `consumer.instance.timeout.ms`. |

---

## Résumé

- **REST Proxy** donne accès à Kafka en **HTTP**, pour les programmes qui ne peuvent pas utiliser une bibliothèque cliente. Pour Kafka, le client est REST Proxy.
- L'**API v3** (`/v3/clusters/{id}/...`) sert à **administrer** (brokers, topics, configurations, groupes, lag) et à **produire**.
- Avec l'API v3, une production peut répondre `HTTP 200` et avoir échoué : il faut lire **`error_code`**.
- L'**API v2** sert à **consommer** : on crée une **instance de consumer** dans REST Proxy, on l'abonne, on lit, on valide, puis on la **supprime**.
- Les règles de Kafka ne changent pas : la clé décide de la partition, une partition n'est lue que par une instance par groupe, les offsets validés sont dans `__consumer_offsets`.
- Avec Schema Registry, REST Proxy produit et consomme en **Avro** (`schema_id`, `schema_version`).
- REST Proxy est plus lent qu'un client natif, et c'est un serveur de plus à faire tourner et à **sécuriser** : par défaut, n'importe qui qui peut le joindre peut lire, écrire et supprimer des topics.

## Questions de vérification

1. Citez deux situations où REST Proxy est un bon choix, et une où il vaut mieux l'éviter.
2. Pourquoi faut-il l'identifiant du cluster dans les URL de l'API v3 ?
3. Une production en v3 renvoie `HTTP 200`. Le message est-il forcément écrit dans Kafka ?
4. Où vit une instance de consumer de l'API v2 ? Que se passe-t-il si REST Proxy redémarre ?
5. Deux instances REST du même groupe lisent un topic à 3 partitions. Combien de partitions chacune lit-elle ? Et avec 4 instances ?

<details>
<summary>Réponses</summary>

1. Bons choix : un script shell, une application web ou un objet connecté sans bibliothèque Kafka ; un réseau où seul HTTP est autorisé. À éviter : une application à fort débit, qui gagne à utiliser un client natif (envoi par lots, pas d'aller-retour HTTP par message).
2. Parce qu'un même REST Proxy pourrait, en principe, donner accès à plusieurs clusters : l'URL désigne la ressource sans ambiguïté.
3. Non : le résultat réel est dans `error_code`. Seul `error_code: 200` garantit l'écriture.
4. Dans la mémoire du serveur REST Proxy. S'il redémarre, l'instance disparaît : il faut la recréer et l'abonner. Les offsets validés, eux, sont conservés dans Kafka : la lecture reprend où elle s'était arrêtée.
5. 2 et 1. Avec 4 instances, 3 lisent une partition chacune et la quatrième ne reçoit rien, comme à l'atelier 4.

</details>

## Bonus

### Bonus 1 — Le format binaire

Créez une instance avec `"format": "binary"` et lisez `commandes-rest` avec `Accept: application/vnd.kafka.binary.v2+json`. Les clés et valeurs arrivent encodées en **base64** : décodez-en une avec `echo '<valeur>' | base64 -d`. Quand ce format est-il utile ?

### Bonus 2 — Lire en Avro avec l'API v2

Créez une instance au format `avro` dans un nouveau groupe, abonnez-la à `commandes-avro`, puis lisez avec `Accept: application/vnd.kafka.avro.v2+json`. REST Proxy récupère les schémas dans Schema Registry et renvoie des commandes en JSON, quelle que soit leur version.

### Bonus 3 — Un avant-goût du projet Vélib

Avec une clé d'API JCDecaux (gratuite, sur le site développeur de JCDecaux), une seule commande suffit pour envoyer l'état de toutes les stations d'une ville dans Kafka, sans écrire de programme :

```bash
export JCDECAUX_API_KEY=<votre clé>
curl -s -X POST -H "Content-Type: application/json" \
  --data '{"topic_name": "velib-stations-rest", "partitions_count": 3, "replication_factor": 3}' \
  $RP/v3/clusters/$CID/topics > /dev/null

curl -s "https://api.jcdecaux.com/vls/v1/stations?contract=lyon&apiKey=$JCDECAUX_API_KEY" | \
  jq -c '.[] | {key: {type: "JSON", data: (.number | tostring)}, value: {type: "JSON", data: .}}' | \
  curl -s -X POST -H "Content-Type: application/json" --data-binary @- \
    $RP/v3/clusters/$CID/topics/velib-stations-rest/records | jq -s 'map(.error_code) | group_by(.) | map({code: .[0], nombre: length})'
```

- Le premier `jq` transforme chaque station en enregistrement REST Proxy, avec le **numéro de station** comme clé.
- Le dernier `jq -s` regroupe les réponses et compte les codes : vous devez voir uniquement des `200`.

Lisez le topic avec `kafka-console-consumer.sh`. Pourquoi le numéro de station est-il une bonne clé ? Réponse dans le projet final.

---

*Atelier suivant : **Atelier 8 — Traitement de flux**.*

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur.*
