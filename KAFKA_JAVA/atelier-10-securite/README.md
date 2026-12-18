# Atelier 10 — Sécurité : SASL_SSL, SCRAM et ACL

> **Auteur : Dr. Ing. Maher HENI** — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur ([licence](../LICENCE.md)).

| Durée | Niveau | Chapitre du cours | Version Java |
| --- | --- | --- | --- |
| 3 h (2 h de commandes + 1 h de code) | Intermédiaire à avancé (atelier complémentaire) | Chapitre 10 : sécurité, chiffrement TLS, authentification SASL, autorisations | Java 17 · kafka-clients 4.4.0 · TLS + SASL/SCRAM |

## Objectifs

À la fin de cet atelier, vous saurez :

1. Expliquer les trois piliers de la sécurité de Kafka : **chiffrement**, **authentification**, **autorisation**.
2. Créer une **autorité de certification** et les **certificats** des nœuds, avec `openssl` et `keytool`.
3. Démarrer un cluster KRaft **sans aucun écouteur en clair** : TLS partout, SCRAM pour les clients, PLAIN pour le quorum.
4. Gérer des **utilisateurs SCRAM** : créer, lister, changer un mot de passe, supprimer.
5. Donner des droits précis avec les **ACL** (*Access Control Lists*), selon le principe du **moindre privilège**.
6. Reconnaître une erreur d'**authentification** et une erreur d'**autorisation**.
7. Connecter une application Java à un cluster sécurisé, et gérer utilisateurs et ACL par programme.

## Prérequis

- **Ateliers 1 à 4 terminés**.
- `openssl` (déjà présent sur Ubuntu) et `keytool` (fourni avec Java, installé à l'atelier 1).
- Cet atelier crée un **second cluster**, sécurisé, sur d'autres ports. Pour économiser la mémoire, le cluster de l'atelier 1 sera arrêté à l'étape 2.
- Dans chaque terminal :

  ```bash
  export BS=localhost:9092,localhost:9192,localhost:9292            # cluster de l'atelier 1
  export BS_SECU=localhost:9094,localhost:9194,localhost:9294       # cluster sécurisé
  export ADMIN=~/kafka-securite/clients/admin.properties
  export ALICE=~/kafka-securite/clients/alice.properties
  export BRUNO=~/kafka-securite/clients/bruno.properties
  cd ~/kafka-ateliers/KAFKA_JAVA/atelier-10-securite
  ```

**Contenu du dossier** :

| Dossier | Contenu |
| --- | --- |
| [`scripts/`](scripts/) | Création des certificats, préparation, formatage, démarrage et arrêt du cluster sécurisé, nettoyage. |
| [`config/`](config/) | Les modèles de configuration des nœuds et des clients. |

> **Les mots de passe** de cet atelier sont écrits dans `scripts/env.sh` pour simplifier. En production, ils ne sont **jamais** dans un dépôt Git : ils viennent d'un coffre-fort de secrets ou de variables injectées au déploiement.

## Déroulé

| Partie | Contenu | Durée |
| --- | --- | --- |
| Notions | Chiffrement, authentification, autorisation | 15 min |
| Partie A | Commandes natives, en 9 étapes | 1 h 45 |
| Partie B | Code Java : clients sécurisés, utilisateurs et ACL par programme | 1 h |
| Fin | Erreurs fréquentes, résumé, questions, bonus | — |

---

## Les notions à connaître

| Notion | Explication |
| --- | --- |
| **PLAINTEXT** | Le protocole par défaut, utilisé depuis l'atelier 1 : ni chiffrement, ni authentification. N'importe qui sur le réseau peut lire les messages, en écrire, ou supprimer des topics. |
| **Chiffrement (TLS)** | Les échanges sont chiffrés : un espion sur le réseau ne voit que des octets illisibles. TLS permet aussi au client de vérifier qu'il parle au **bon serveur**, grâce à son certificat. |
| **Certificat** | Une carte d'identité numérique : un nom (`CN=localhost`), une clé publique, et la **signature** d'une autorité de certification. |
| **Autorité de certification (CA)** | L'organisme qui signe les certificats. Un client qui fait confiance à la CA fait confiance à tous les certificats qu'elle a signés. Ici, nous créons notre propre CA de formation. |
| **Keystore** (magasin de clés) | Le fichier qui contient l'**identité** d'un serveur : sa clé privée et son certificat. À protéger. |
| **Truststore** (magasin de confiance) | Le fichier qui contient les certificats des **CA de confiance**. Les clients en ont besoin pour vérifier les serveurs. Il ne contient rien de secret. |
| **Authentification (SASL)** | Prouver **qui l'on est**. SASL est un cadre qui propose plusieurs mécanismes : PLAIN, SCRAM, GSSAPI (Kerberos), OAUTHBEARER. |
| **SCRAM-SHA-512** | Un mécanisme où le mot de passe ne circule **jamais** : client et serveur prouvent qu'ils connaissent le secret par un échange de calculs. Le cluster ne stocke qu'une **empreinte salée**. Les comptes se gèrent à chaud, sans redémarrage. |
| **PLAIN** | Un mécanisme simple : nom et mot de passe envoyés tels quels, donc à n'utiliser qu'avec TLS. Ici, il sert aux échanges entre contrôleurs. |
| **SASL_SSL** | TLS (chiffrement) **et** SASL (authentification) sur le même écouteur : c'est la combinaison recommandée. |
| **Principal** | L'identité authentifiée d'un client, par exemple `User:alice`. Les autorisations s'appliquent aux principals. |
| **Autorisation (ACL)** | Décider **ce qu'un principal a le droit de faire** : une ACL dit « `User:alice` peut **écrire** (*Write*) dans le topic `commandes-securisees` ». |
| **Super-utilisateur** | Un principal qui a tous les droits, sans ACL (`super.users`). À réserver à l'administration et aux nœuds eux-mêmes. |
| **Moindre privilège** | Ne donner à chaque application que les droits strictement nécessaires. |

**Le cluster sécurisé** :

```
  clients (alice, bruno, admin)                              cluster sécurisé (3 nœuds sur la même machine)
  ┌─────────────────────┐   SASL_SSL : TLS + SCRAM-SHA-512   ┌──────────────────────────────────────────────┐
  │ truststore (CA)     │ ─────────────────────────────────► │ CLIENTS   :9094 / :9194 / :9294               │
  │ utilisateur + mdp   │                                    │   - réplication entre nœuds (SCRAM, admin)    │
  └─────────────────────┘                                    │ CONTROLLER :9095 / :9195 / :9295              │
                                                             │   - quorum KRaft (TLS + PLAIN, controleur)    │
                                                             │ keystore (certificat signé par la CA)         │
                                                             │ StandardAuthorizer : ACL, refus par défaut    │
                                                             └──────────────────────────────────────────────┘
```

| Question | Mécanisme | Erreur en cas d'échec |
| --- | --- | --- |
| La connexion est-elle confidentielle ? | TLS | `SslAuthenticationException` (certificat non reconnu) |
| Qui es-tu ? | SASL/SCRAM | `SaslAuthenticationException` |
| As-tu le droit de faire cela ? | ACL | `TopicAuthorizationException`, `GroupAuthorizationException`… |

---

## Partie A — Commandes natives

### Étape 1 — Le problème : tout circule en clair

Sur le cluster de l'atelier 1, **sans aucun mot de passe**, n'importe qui peut créer, lire et supprimer un topic :

```bash
kafka-topics.sh --bootstrap-server $BS --create --topic donnees-sensibles --partitions 1 --replication-factor 3
echo "carte=4970-1234-5678-9012" | kafka-console-producer.sh --bootstrap-server $BS --topic donnees-sensibles
kafka-console-consumer.sh --bootstrap-server $BS --topic donnees-sensibles --from-beginning --timeout-ms 5000
kafka-topics.sh --bootstrap-server $BS --delete --topic donnees-sensibles
```

**Et sur le réseau ?** (facultatif, nécessite `sudo apt install -y tcpdump`) Dans un terminal, écoutez le trafic du port 9092 :

```bash
sudo tcpdump -i lo -A -s 0 'tcp port 9092' | grep --line-buffered carte
```

Dans un autre, recréez le topic et renvoyez le message (deux premières commandes ci-dessus).

**Ce que vous devez voir** : `carte=4970-1234-5678-9012` en clair dans la capture. Toute personne capable d'écouter le réseau lit les messages. `Ctrl+C` pour arrêter `tcpdump`, puis supprimez le topic.

### Étape 2 — Créer les certificats

Arrêtez d'abord le cluster de l'atelier 1, pour libérer de la mémoire :

```bash
~/kafka-ateliers/KAFKA_JAVA/atelier-01-installation/scripts/08_arreter_cluster.sh
```

Puis créez la CA et le certificat des nœuds :

```bash
cat scripts/01_creer_certificats.sh
./scripts/01_creer_certificats.sh
```

Le script suit les 6 étapes classiques :

| Étape | Commande | Résultat |
| --- | --- | --- |
| 1. Créer la CA | `openssl req -new -x509 ...` | `ca.key` (clé privée de la CA, **secrète**) et `ca.crt` (certificat public) |
| 2. Créer la paire de clés des nœuds | `keytool -genkeypair ...` | `noeud.keystore.p12`, avec un certificat provisoire |
| 3. Demander une signature | `keytool -certreq ...` | `noeud.csr` (*Certificate Signing Request*) |
| 4. Faire signer par la CA | `openssl x509 -req ...` | `noeud.crt`, signé par la CA |
| 5. Importer la CA puis le certificat signé | `keytool -importcert ...` | Le keystore contient la chaîne complète |
| 6. Créer le truststore | `keytool -importcert ...` | `truststore.p12`, avec le certificat de la CA |

Le certificat contient une extension **SAN** (*Subject Alternative Name*) : `DNS:localhost,IP:127.0.0.1`. Les clients vérifient que le nom du serveur qu'ils contactent figure dans le certificat : c'est ce qui empêche un faux serveur de se faire passer pour le vrai.

**Inspectez le résultat** :

```bash
cd ~/kafka-securite/certs
openssl x509 -in noeud.crt -noout -subject -issuer -dates -ext subjectAltName
keytool -list -keystore noeud.keystore.p12 -storepass formation-ssl
keytool -list -keystore truststore.p12 -storepass formation-ssl
cd -
```

**Ce que vous devez voir** :

- le sujet `CN = localhost`, signé par (`issuer`) `CN = CA Formation Kafka`, valable 1 an, avec le SAN ;
- dans le keystore, deux entrées : `ca` (`trustedCertEntry`) et `noeud` (`PrivateKeyEntry`) ;
- dans le truststore, une seule entrée : `ca`.

### Étape 3 — Configurer le cluster sécurisé

```bash
cat config/server-securise.properties.modele
./scripts/02_preparer_cluster_securise.sh
```

Le script remplace les variables du modèle (numéro de nœud, ports, chemins, mots de passe) et crée les 3 configurations des nœuds, ainsi que les fichiers de connexion des clients.

| Réglage | Rôle |
| --- | --- |
| `listeners=CLIENTS://...:9094,CONTROLLER://...:9095` | Deux écouteurs, et **aucun en PLAINTEXT**. Le nom d'un écouteur est libre. |
| `listener.security.protocol.map=CLIENTS:SASL_SSL,CONTROLLER:SASL_SSL` | Le protocole de chaque écouteur. |
| `ssl.keystore.*`, `ssl.truststore.*` | L'identité du nœud et la CA de confiance. |
| `listener.name.clients.sasl.enabled.mechanisms=SCRAM-SHA-512` | Le mécanisme d'authentification des clients. |
| `listener.name.clients.scram-sha-512.sasl.jaas.config` | Les identifiants du nœud quand il se connecte aux **autres** nœuds pour la réplication : il se présente comme `admin`. |
| `listener.name.controller.sasl.enabled.mechanisms=PLAIN` | Le quorum utilise PLAIN, protégé par TLS. SCRAM y est impossible : les comptes SCRAM sont stockés dans les métadonnées, que gèrent justement les contrôleurs. |
| `user_controleur="..."` | Dans le JAAS de PLAIN, la liste des comptes acceptés : un seul, `controleur`. |
| `authorizer.class.name=...StandardAuthorizer` | Active les ACL. Les ACL sont stockées dans les métadonnées KRaft. |
| `super.users=User:admin;User:controleur` | Les super-utilisateurs : l'administrateur et les nœuds eux-mêmes. |
| `allow.everyone.if.no.acl.found=false` | Sans ACL sur une ressource, l'accès est **refusé**. |

**Les fichiers des clients** :

```bash
ls -l ~/kafka-securite/clients/
cat $ALICE
```

**Ce que vous devez voir** : 4 fichiers en `-rw-------` (lisibles par vous seul, car ils contiennent un mot de passe). Chacun indique le protocole `SASL_SSL`, le mécanisme `SCRAM-SHA-512`, l'utilisateur et le truststore.

### Étape 4 — Formater et démarrer

```bash
cat scripts/03_formater_cluster_securise.sh
./scripts/03_formater_cluster_securise.sh
./scripts/04_demarrer_cluster_securise.sh
```

**Le point important** : l'option `--add-scram 'SCRAM-SHA-512=[name=admin,password=...]'` de `kafka-storage.sh format` crée le compte `admin` **dès le formatage**. Sans lui, les nœuds ne pourraient pas s'authentifier entre eux au premier démarrage : il n'existerait encore aucun compte.

**Ce que vous devez voir** : l'état du quorum, avec un `LeaderId` et 3 votants. Le script l'a obtenu en se connectant **en tant qu'admin**.

**Regardez le certificat présenté par un nœud** :

```bash
openssl s_client -connect localhost:9094 -CAfile ~/kafka-securite/certs/ca.crt -verify_hostname localhost < /dev/null 2>/dev/null \
  | grep -E 'subject=|issuer=|Verify return code'
```

**Ce que vous devez voir** : le certificat `CN = localhost`, émis par la CA de formation, et `Verify return code: 0 (ok)` : la chaîne de confiance et le nom sont valides.

### Étape 5 — L'authentification

**Sans configuration de sécurité** (comme un client de l'atelier 1) :

```bash
timeout 20 kafka-topics.sh --bootstrap-server $BS_SECU --list; echo "code de sortie : $?"
```

**Ce que vous devez voir** : aucune liste ; la commande reste bloquée puis est interrompue par `timeout` (code 124), ou s'arrête sur une erreur de connexion. Le client parle en clair à un serveur qui attend une négociation TLS : ils ne se comprennent pas. Les journaux du nœud mentionnent une erreur de négociation SSL.

**Avec un mauvais mot de passe** :

```bash
kafka-topics.sh --bootstrap-server $BS_SECU --command-config ~/kafka-securite/clients/mauvais-mdp.properties --list
```

**Ce que vous devez voir** : `SaslAuthenticationException: Authentication failed during authentication due to invalid credentials with SASL mechanism SCRAM-SHA-512`. Le message ne dit pas si c'est l'utilisateur ou le mot de passe qui est faux : c'est voulu, pour ne pas aider un attaquant.

**En tant qu'admin** :

```bash
kafka-topics.sh --bootstrap-server $BS_SECU --command-config $ADMIN --create --topic commandes-securisees --partitions 3
kafka-topics.sh --bootstrap-server $BS_SECU --command-config $ADMIN --list
```

**Ce que vous devez voir** : le topic créé, puis listé. Toutes les commandes natives acceptent l'option `--command-config <fichier>`, qui contient les réglages de connexion.

### Étape 6 — Les utilisateurs SCRAM

Créez deux comptes : `alice`, pour l'application qui enregistre les commandes, et `bruno`, pour l'équipe d'analyse.

```bash
kafka-configs.sh --bootstrap-server $BS_SECU --command-config $ADMIN --alter \
  --add-config 'SCRAM-SHA-512=[iterations=8192,password=alice-secret]' --entity-type users --entity-name alice
kafka-configs.sh --bootstrap-server $BS_SECU --command-config $ADMIN --alter \
  --add-config 'SCRAM-SHA-512=[iterations=8192,password=bruno-secret]' --entity-type users --entity-name bruno
kafka-configs.sh --bootstrap-server $BS_SECU --command-config $ADMIN --describe --entity-type users
```

| Élément | Rôle |
| --- | --- |
| `--entity-type users --entity-name alice` | La configuration porte sur l'utilisateur `alice`. |
| `SCRAM-SHA-512=[...]` | Crée (ou remplace) l'identifiant SCRAM de ce mécanisme. |
| `iterations=8192` | Le nombre de passages de la fonction de hachage. Plus il est élevé, plus une attaque par force brute est lente (minimum 4096). |

**Ce que vous devez voir** : `SCRAM credential configs for user-principal 'alice' are SCRAM-SHA-512=iterations=8192`, de même pour `bruno` et `admin`. Le mot de passe n'apparaît **nulle part** : le cluster ne connaît qu'une empreinte salée.

Les comptes sont actifs **immédiatement**, sans redémarrage. Vérifiez qu'alice peut se connecter :

```bash
kafka-topics.sh --bootstrap-server $BS_SECU --command-config $ALICE --list
```

**Ce que vous devez voir** : la connexion réussit, mais **aucun topic** n'est listé : alice est authentifiée, mais n'a encore le droit de voir aucun topic.

### Étape 7 — Les ACL : authentifié n'est pas autorisé

**Alice essaie d'écrire** :

```bash
echo "commande-1" | kafka-console-producer.sh --bootstrap-server $BS_SECU --topic commandes-securisees --command-config $ALICE
```

**Ce que vous devez voir** : `TopicAuthorizationException: Not authorized to access topics: [commandes-securisees]`. Alice est bien connectée (l'authentification a réussi), mais aucune ACL ne l'autorise : refus par défaut.

**Donnez-lui le droit d'écrire** :

```bash
kafka-acls.sh --bootstrap-server $BS_SECU --command-config $ADMIN --add \
  --allow-principal User:alice --producer --topic commandes-securisees
```

`--producer` est un raccourci qui ajoute les opérations `Write`, `Describe` et `Create` sur le topic. Relancez l'envoi, avec plusieurs messages :

```bash
kafka-console-producer.sh --bootstrap-server $BS_SECU --topic commandes-securisees --command-config $ALICE
```

**Ce que vous devez voir** : plus d'erreur. Tapez quelques commandes, puis `Ctrl+C`.

**Bruno essaie de lire** :

```bash
kafka-console-consumer.sh --bootstrap-server $BS_SECU --topic commandes-securisees --from-beginning \
  --command-config $BRUNO --group analytique --timeout-ms 10000
```

**Ce que vous devez voir** : `TopicAuthorizationException`. Donnez-lui le droit de lire le topic, mais **pas encore** le groupe :

```bash
kafka-acls.sh --bootstrap-server $BS_SECU --command-config $ADMIN --add \
  --allow-principal User:bruno --operation Read --operation Describe --topic commandes-securisees
```

Relancez le consumer. **Ce que vous devez voir** : `GroupAuthorizationException: Not authorized to access group: analytique`. Pour lire dans un groupe, il faut **deux** droits : sur le topic et sur le groupe.

```bash
kafka-acls.sh --bootstrap-server $BS_SECU --command-config $ADMIN --add \
  --allow-principal User:bruno --operation Read --group analytique
```

Relancez le consumer. **Ce que vous devez voir** : les commandes d'alice. Le raccourci `--consumer --topic <t> --group <g>` crée en une fois les trois ACL que vous venez d'ajouter.

**Listez les ACL** :

```bash
kafka-acls.sh --bootstrap-server $BS_SECU --command-config $ADMIN --list
kafka-acls.sh --bootstrap-server $BS_SECU --command-config $ADMIN --list --principal User:bruno
```

**Ce que vous devez voir** : pour chaque ressource (`ResourcePattern(resourceType=TOPIC, name=commandes-securisees, patternType=LITERAL)`), ses ACL : principal, hôte (`*` = depuis n'importe quelle adresse), opération et permission (`ALLOW`).

**Le moindre privilège, vérifié** : bruno peut-il écrire ? Alice peut-elle lire ?

```bash
echo "intrus" | kafka-console-producer.sh --bootstrap-server $BS_SECU --topic commandes-securisees --command-config $BRUNO
kafka-console-consumer.sh --bootstrap-server $BS_SECU --topic commandes-securisees --from-beginning \
  --command-config $ALICE --group test-alice --timeout-ms 10000
```

**Ce que vous devez voir** : deux refus. Chacun ne peut faire que ce dont il a besoin.

### Étape 8 — Interdire, préfixes et hôtes

**Une interdiction l'emporte toujours sur une autorisation** :

```bash
kafka-acls.sh --bootstrap-server $BS_SECU --command-config $ADMIN --add \
  --deny-principal User:bruno --operation Read --topic commandes-securisees
```

Relancez le consumer de bruno : **refusé**, alors que l'ACL `ALLOW` existe toujours. Retirez l'interdiction (l'outil demande confirmation, ou ajoutez `--force`) :

```bash
kafka-acls.sh --bootstrap-server $BS_SECU --command-config $ADMIN --remove --force \
  --deny-principal User:bruno --operation Read --topic commandes-securisees
```

**Les ACL par préfixe** : donner à alice le droit d'écrire dans **tous** les topics dont le nom commence par `boutique-` :

```bash
kafka-acls.sh --bootstrap-server $BS_SECU --command-config $ADMIN --add \
  --allow-principal User:alice --producer --topic boutique- --resource-pattern-type prefixed
kafka-topics.sh --bootstrap-server $BS_SECU --command-config $ADMIN --create --topic boutique-paiements --partitions 3
kafka-topics.sh --bootstrap-server $BS_SECU --command-config $ADMIN --create --topic comptabilite --partitions 3
echo "paiement-1" | kafka-console-producer.sh --bootstrap-server $BS_SECU --topic boutique-paiements --command-config $ALICE
echo "ecriture-1" | kafka-console-producer.sh --bootstrap-server $BS_SECU --topic comptabilite --command-config $ALICE
```

**Ce que vous devez voir** : le premier envoi réussit, le second est refusé. Les ACL par préfixe évitent de créer une ACL à chaque nouveau topic, à condition d'adopter une **convention de nommage** (un préfixe par application ou par équipe).

**Restreindre l'adresse d'origine** : l'option `--allow-host <adresse IP>` limite une ACL aux connexions venant de cette adresse (par défaut `*`, toutes).

| Raccourci ou option de `kafka-acls.sh` | Effet |
| --- | --- |
| `--producer --topic T` | `Write`, `Describe`, `Create` sur le topic T |
| `--consumer --topic T --group G` | `Read`, `Describe` sur T, et `Read` sur le groupe G |
| `--operation <op>` | Une opération précise : `Read`, `Write`, `Create`, `Delete`, `Alter`, `Describe`, `All`… |
| `--resource-pattern-type prefixed` | Le nom est un préfixe (par défaut `literal` : nom exact) |
| `--allow-host` / `--deny-host` | Limiter à une adresse IP |
| `--cluster` | Ressource « cluster » (par exemple `Alter` pour administrer) |
| `--transactional-id <id>` | Ressource pour les producers transactionnels (atelier 8) |

### Étape 9 — Gérer les comptes dans le temps

**Changer un mot de passe** (même commande que la création) :

```bash
kafka-configs.sh --bootstrap-server $BS_SECU --command-config $ADMIN --alter \
  --add-config 'SCRAM-SHA-512=[iterations=8192,password=bruno-nouveau]' --entity-type users --entity-name bruno
kafka-topics.sh --bootstrap-server $BS_SECU --command-config $BRUNO --list
```

**Ce que vous devez voir** : `SaslAuthenticationException` : le fichier `bruno.properties` contient l'ancien mot de passe. Les connexions **déjà ouvertes** restent actives ; seules les nouvelles sont refusées. Remettez l'ancien mot de passe (`bruno-secret`) avec la même commande.

**Supprimer un compte** et ses ACL, quand une application est retirée. Avec `--remove`, on précise exactement les ACL à retirer : `--remove --topic T` sans principal retirerait les ACL de **tous** les utilisateurs du topic.

```bash
kafka-acls.sh --bootstrap-server $BS_SECU --command-config $ADMIN --remove --force \
  --allow-principal User:bruno --operation Read --operation Describe --topic commandes-securisees
kafka-acls.sh --bootstrap-server $BS_SECU --command-config $ADMIN --remove --force \
  --allow-principal User:bruno --operation Read --group analytique
kafka-configs.sh --bootstrap-server $BS_SECU --command-config $ADMIN --alter --delete-config 'SCRAM-SHA-512' --entity-type users --entity-name bruno
```

Ne lancez ces deux commandes qu'**après** la partie B, qui utilise bruno : sinon recréez le compte et ses ACL (étapes 6 et 7).

**Ce qui reste à protéger**, et que cet atelier ne couvre pas :

- les **données sur disque** ne sont pas chiffrées par Kafka : on utilise le chiffrement du disque ou du système de fichiers ;
- les fichiers de configuration contiennent des mots de passe : droits restreints (`chmod 600`) et coffre-fort de secrets ;
- la clé privée de la CA (`ca.key`) doit être conservée hors des serveurs ;
- les certificats **expirent** (ici au bout d'un an) : il faut les renouveler avant.

### Récapitulatif des commandes natives

| Besoin | Commande |
| --- | --- |
| Inspecter un certificat | `openssl x509 -in <fichier.crt> -noout -subject -issuer -dates -ext subjectAltName` |
| Contenu d'un keystore ou truststore | `keytool -list -keystore <fichier.p12> -storepass <mdp>` |
| Tester le TLS d'un nœud | `openssl s_client -connect localhost:9094 -CAfile ca.crt -verify_hostname localhost` |
| Formater avec un compte SCRAM initial | `kafka-storage.sh format ... --add-scram 'SCRAM-SHA-512=[name=admin,password=...]'` |
| Toute commande sur le cluster sécurisé | ajouter `--command-config <fichier client>` |
| Créer ou modifier un utilisateur | `kafka-configs.sh --alter --add-config 'SCRAM-SHA-512=[iterations=8192,password=...]' --entity-type users --entity-name <u>` |
| Lister les utilisateurs | `kafka-configs.sh --describe --entity-type users` |
| Supprimer un utilisateur | `kafka-configs.sh --alter --delete-config 'SCRAM-SHA-512' --entity-type users --entity-name <u>` |
| Autoriser un producer / un consumer | `kafka-acls.sh --add --allow-principal User:<u> --producer --topic <t>` / `--consumer --topic <t> --group <g>` |
| Interdire | `kafka-acls.sh --add --deny-principal User:<u> --operation <op> --topic <t>` |
| Lister / retirer des ACL | `kafka-acls.sh --list [--principal User:<u>]` / `kafka-acls.sh --remove --force ...` |

---

## Partie B — Code Java

### B.1 Le module de l'atelier

| Fichier | Rôle |
| --- | --- |
| `Parametres.java` | Les réglages de sécurité communs (`SASL_SSL`, `SCRAM-SHA-512`, truststore), et la traduction des erreurs de sécurité. |
| `ProducteurSecurise.java` | Un producer authentifié. |
| `ConsumerSecurise.java` | Un consumer authentifié, dans un groupe. |
| `AdminSecurise.java` | Liste les utilisateurs et les ACL, et crée un compte en lecture seule, par programme. |

```bash
cd ~/kafka-ateliers/KAFKA_JAVA
mvn -q -pl atelier-10-securite compile
```

**L'utilisateur et le mot de passe ne sont pas dans le code** : ils viennent des variables d'environnement `KAFKA_USER` et `KAFKA_PASSWORD`.

### B.2 Les réglages de sécurité : `Parametres.securite()`

```java
props.put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, "SASL_SSL");
props.put(SaslConfigs.SASL_MECHANISM, "SCRAM-SHA-512");
props.put(SaslConfigs.SASL_JAAS_CONFIG,
        "org.apache.kafka.common.security.scram.ScramLoginModule required username=\"alice\" password=\"...\";");
props.put(SslConfigs.SSL_TRUSTSTORE_LOCATION_CONFIG, "~/kafka-securite/certs/truststore.p12");
props.put(SslConfigs.SSL_TRUSTSTORE_PASSWORD_CONFIG, "formation-ssl");
```

Ce sont exactement les lignes des fichiers `~/kafka-securite/clients/*.properties` utilisés en partie A. Le reste du code (producer, consumer) ne change **pas** : la sécurité est une affaire de configuration.

| Exception | Signification |
| --- | --- |
| `SaslAuthenticationException` | Authentification refusée : utilisateur inconnu ou mauvais mot de passe. |
| `SslAuthenticationException` | Négociation TLS refusée : le certificat du serveur n'est pas signé par une CA du truststore, ou ne porte pas le bon nom. |
| `TopicAuthorizationException` | Authentifié, mais pas autorisé sur ce topic. |
| `GroupAuthorizationException` | Authentifié, mais pas autorisé sur ce groupe de consumers. |

### B.3 Produire et consommer

```bash
cd ~/kafka-ateliers/KAFKA_JAVA

# alice, qui a le droit d'écrire
KAFKA_USER=alice KAFKA_PASSWORD=alice-secret mvn -q -pl atelier-10-securite exec:java \
    -Dexec.mainClass=fr.formation.kafka.atelier10.ProducteurSecurise

# bruno, qui n'a pas le droit d'écrire
KAFKA_USER=bruno KAFKA_PASSWORD=bruno-secret mvn -q -pl atelier-10-securite exec:java \
    -Dexec.mainClass=fr.formation.kafka.atelier10.ProducteurSecurise

# alice, avec un mauvais mot de passe
KAFKA_USER=alice KAFKA_PASSWORD=faux mvn -q -pl atelier-10-securite exec:java \
    -Dexec.mainClass=fr.formation.kafka.atelier10.ProducteurSecurise
```

**Ce que vous devez voir** :

1. 5 commandes envoyées, avec leur partition et leur offset ;
2. `Refusé : AUTORISATION refusée sur le topic : il manque une ACL` ;
3. `Refusé : AUTHENTIFICATION refusée : utilisateur inconnu ou mauvais mot de passe`.

Puis le consumer, en tant que bruno, dans le groupe autorisé, puis dans un autre :

```bash
KAFKA_USER=bruno KAFKA_PASSWORD=bruno-secret mvn -q -pl atelier-10-securite exec:java \
    -Dexec.mainClass=fr.formation.kafka.atelier10.ConsumerSecurise
KAFKA_USER=bruno KAFKA_PASSWORD=bruno-secret mvn -q -pl atelier-10-securite exec:java \
    -Dexec.mainClass=fr.formation.kafka.atelier10.ConsumerSecurise -Dexec.args="autre-groupe"
```

**Ce que vous devez voir** : les commandes dans le groupe `analytique` (`Ctrl+C` pour arrêter), puis `AUTORISATION refusée sur le groupe de consumers` dans `autre-groupe`.

**À vous** : retirez temporairement le truststore (`KAFKA_TRUSTSTORE=/tmp/inexistant.p12`). Quelle erreur obtenez-vous ? Et avec un truststore qui contient une autre CA (créez-en une avec la commande `openssl req` de l'étape 2) ?

### B.4 Gérer utilisateurs et ACL par programme : `AdminSecurise.java`

```java
// Un compte SCRAM
admin.alterUserScramCredentials(List.of(new UserScramCredentialUpsertion("charlie",
        new ScramCredentialInfo(ScramMechanism.SCRAM_SHA_512, 8192), "charlie-secret"))).all().get();

// Une ACL : User:charlie peut lire (READ) le topic commandes-securisees, depuis n'importe où (*)
new AclBinding(new ResourcePattern(ResourceType.TOPIC, "commandes-securisees", PatternType.LITERAL),
               new AccessControlEntry("User:charlie", "*", AclOperation.READ, AclPermissionType.ALLOW));
admin.createAcls(acls).all().get();

// Lister
admin.describeUserScramCredentials().all().get();
admin.describeAcls(AclBindingFilter.ANY).values().get();
```

| Classe | Rôle |
| --- | --- |
| `ResourcePattern` | La ressource : type (`TOPIC`, `GROUP`, `CLUSTER`, `TRANSACTIONAL_ID`), nom, et type de motif (`LITERAL` ou `PREFIXED`). |
| `AccessControlEntry` | Le droit : principal, hôte, opération, `ALLOW` ou `DENY`. |
| `AclBinding` | L'association des deux : une ACL. |
| `AclBindingFilter.ANY` | Un filtre qui accepte toutes les ACL. |

**Lancez-le en tant qu'admin**, puis créez un compte de lecture pour charlie :

```bash
KAFKA_USER=admin KAFKA_PASSWORD=admin-secret mvn -q -pl atelier-10-securite exec:java
KAFKA_USER=admin KAFKA_PASSWORD=admin-secret mvn -q -pl atelier-10-securite exec:java \
    -Dexec.args="creer-lecteur charlie charlie-secret commandes-securisees"
KAFKA_USER=charlie KAFKA_PASSWORD=charlie-secret mvn -q -pl atelier-10-securite exec:java \
    -Dexec.mainClass=fr.formation.kafka.atelier10.ConsumerSecurise -Dexec.args="charlie-tableau-de-bord"
```

**Ce que vous devez voir** : les utilisateurs (`admin`, `alice`, `bruno`, puis `charlie`) avec leur mécanisme et leurs itérations ; les ACL des étapes 7 et 8, puis les trois de charlie ; enfin charlie lit les commandes dans le groupe `charlie-tableau-de-bord`, autorisé par le préfixe `charlie-`.

Lancez `AdminSecurise` **en tant qu'alice** : **Ce que vous devez voir** : un refus. Gérer les comptes et les ACL demande le droit `Alter` sur le cluster, réservé ici aux super-utilisateurs.

### B.5 Exercices

1. Écrivez un programme `RevoquerUtilisateur`, qui supprime toutes les ACL d'un principal (`admin.deleteAcls(...)` avec un `AclBindingFilter` sur ce principal) puis son compte (`UserScramCredentialDeletion`).
2. Ajoutez au producer la variable `KAFKA_TRANSACTIONAL_ID` pour le rendre transactionnel (atelier 8). Quelle ACL faut-il ajouter à alice ? (Indice : `--transactional-id`.)
3. Le mot de passe JAAS est construit par concaténation de texte : que se passe-t-il si un mot de passe contient un guillemet `"` ? Comment le gérer ?

---

## Revenir au cluster de l'atelier 1

Le cluster sécurisé est indépendant : arrêtez-le, puis redémarrez celui de l'atelier 1.

```bash
./scripts/05_arreter_cluster_securise.sh
~/kafka-ateliers/KAFKA_JAVA/atelier-01-installation/scripts/05_demarrer_cluster.sh
```

Pour tout supprimer (données, certificats, configurations du cluster sécurisé) : `./scripts/06_nettoyer.sh`.

## Option Docker

Le principe est identique avec l'image `apache/kafka` : on monte dans chaque conteneur le dossier des certificats (`~/kafka-securite/certs`) et un fichier de configuration généré par `02_preparer_cluster_securise.sh`, en adaptant les chemins et les noms d'hôtes. Le certificat doit alors contenir, dans son SAN, les noms des conteneurs (`DNS:kafka-1,DNS:kafka-2,DNS:kafka-3`) en plus de `localhost` : modifiez la variable `SAN` du script `01_creer_certificats.sh`. C'est un bon exercice de synthèse, mais l'installation native de cet atelier suffit pour comprendre tous les mécanismes.

---

## Erreurs fréquentes

| Symptôme | Cause probable | Solution |
| --- | --- | --- |
| Un nœud s'arrête au démarrage, erreur sur le keystore | Chemin ou mot de passe du keystore incorrect. | Vérifiez `ssl.keystore.location` et `ssl.keystore.password` ; `keytool -list` doit ouvrir le fichier. |
| Les nœuds démarrent mais le quorum ne se forme pas | Erreur dans le JAAS de l'écouteur `CONTROLLER` (utilisateur `controleur`), ou `sasl.mechanism.controller.protocol` absent. | Lisez `~/kafka-logs/securise/node-1/server.log` ; comparez avec le modèle. |
| Les nœuds n'arrivent pas à répliquer, erreurs d'authentification entre eux | Le compte `admin` n'existe pas : formatage sans `--add-scram`. | `./scripts/06_nettoyer.sh`, puis recommencez depuis l'étape 2. |
| Le client reste bloqué, puis échoue sans message clair | Client en PLAINTEXT vers un écouteur SASL_SSL (fichier `--command-config` oublié). | Ajoutez `--command-config <fichier client>`. |
| `SslAuthenticationException` / `PKIX path building failed` | Le truststore ne contient pas la CA qui a signé le certificat du serveur. | Vérifiez le truststore avec `keytool -list` ; recréez-le à partir de `ca.crt`. |
| `No subject alternative names matching ...` | Le nom utilisé pour se connecter n'est pas dans le SAN du certificat. | Connectez-vous à `localhost`, ou recréez le certificat avec le bon SAN. |
| `SaslAuthenticationException: ... invalid credentials` | Utilisateur inexistant, mauvais mot de passe, ou mauvais mécanisme (`SCRAM-SHA-256` au lieu de `SCRAM-SHA-512`). | `kafka-configs.sh --describe --entity-type users` ; vérifiez le fichier client. |
| `TopicAuthorizationException` | Authentifié, mais aucune ACL n'autorise l'opération sur le topic. | `kafka-acls.sh --list --topic <t>` ; ajoutez l'ACL nécessaire. |
| `GroupAuthorizationException` | Il manque l'ACL `Read` sur le groupe de consumers. | `kafka-acls.sh --add --allow-principal User:<u> --operation Read --group <g>`. |
| Une ACL `ALLOW` existe, mais l'accès est refusé | Une ACL `DENY` correspond aussi : elle l'emporte toujours. | `kafka-acls.sh --list --principal User:<u>`. |
| `kafka-acls.sh --remove` retire trop d'ACL | Filtre trop large (sans principal ni opération). | Précisez toujours `--allow-principal` et `--operation` lors d'une suppression. |

---

## Résumé

- Par défaut (PLAINTEXT), Kafka n'a **ni chiffrement, ni authentification, ni autorisation** : à réserver aux environnements de test.
- **TLS** chiffre les échanges et permet de vérifier le serveur : une **CA** signe les certificats des nœuds (**keystore**), les clients font confiance à la CA (**truststore**). Le **SAN** du certificat doit contenir le nom utilisé pour se connecter.
- **SASL/SCRAM-SHA-512** authentifie les clients sans faire circuler le mot de passe ; les comptes se gèrent à chaud avec `kafka-configs.sh`. En KRaft, le premier compte est créé au formatage (`--add-scram`), et le quorum utilise un autre mécanisme (ici PLAIN sur TLS).
- **SASL_SSL** combine les deux : c'est la configuration recommandée.
- Avec le **StandardAuthorizer**, tout est **refusé par défaut**. Les **ACL** autorisent un principal à faire une opération sur une ressource : topic, groupe, cluster, identifiant transactionnel.
- Lire dans un groupe demande deux droits : `Read` sur le topic et `Read` sur le groupe. Un `DENY` l'emporte sur un `ALLOW`. Les ACL par **préfixe** s'appuient sur une convention de nommage.
- **Authentification** (qui es-tu ?) et **autorisation** (as-tu le droit ?) produisent des erreurs différentes : `SaslAuthenticationException` et `...AuthorizationException`.

## Questions de vérification

1. Quels sont les trois piliers de la sécurité de Kafka, et quel mécanisme correspond à chacun dans cet atelier ?
2. Quelle est la différence entre un keystore et un truststore ? Lequel faut-il donner aux clients ?
3. Pourquoi utilise-t-on `--add-scram` au formatage, et pourquoi le quorum n'utilise-t-il pas SCRAM ?
4. Bruno peut lire le topic `commandes-securisees`, mais obtient `GroupAuthorizationException`. Pourquoi ?
5. Pourquoi SCRAM est-il préférable à PLAIN pour les clients ?

<details>
<summary>Réponses</summary>

1. Le chiffrement (TLS), l'authentification (SASL, ici SCRAM-SHA-512 pour les clients et PLAIN pour le quorum) et l'autorisation (ACL, avec le StandardAuthorizer).
2. Le keystore contient l'identité d'un serveur : sa clé privée et son certificat ; il est secret. Le truststore contient les certificats des CA de confiance ; il n'est pas secret. Les clients ont besoin du truststore (ou, pour librdkafka, du certificat de la CA au format PEM).
3. Les nœuds s'authentifient entre eux en SCRAM dès leur premier démarrage : le compte `admin` doit donc exister avant, dans les métadonnées, d'où sa création au formatage. Le quorum ne peut pas utiliser SCRAM, car les comptes SCRAM sont stockés dans les métadonnées gérées par ce quorum : il faudrait le quorum pour authentifier le quorum.
4. Pour lire dans un groupe, il faut aussi le droit `Read` sur le groupe (ici `analytique`) : le consumer doit pouvoir rejoindre le groupe et valider ses offsets.
5. Avec SCRAM, le mot de passe ne circule jamais (preuve par calcul) et le cluster ne stocke qu'une empreinte salée ; les comptes se gèrent à chaud. Avec PLAIN, le mot de passe est envoyé tel quel (TLS obligatoire) et les comptes sont dans la configuration des nœuds, ce qui demande un redémarrage pour les modifier.

</details>

## Bonus

### Bonus 1 — Les quotas

Limitez le débit d'alice à 1 Mo/s en écriture :

```bash
kafka-configs.sh --bootstrap-server $BS_SECU --command-config $ADMIN --alter \
  --add-config 'producer_byte_rate=1048576' --entity-type users --entity-name alice
```

Mesurez avec `kafka-producer-perf-test.sh --command-config $ALICE ...` avant et après. Que fait le broker quand le quota est dépassé ? (Indice : il ralentit les réponses, il ne refuse pas les messages.)

### Bonus 2 — L'authentification par certificat (mTLS)

Au lieu d'un mot de passe, un client peut s'authentifier avec **son propre certificat**, signé par la CA : `ssl.client.auth=required` sur l'écouteur, et le principal devient le nom du certificat (`User:CN=alice,...`). Créez un certificat pour alice avec la méthode de l'étape 2, ajoutez un écouteur `SSL` avec authentification du client, et donnez les ACL à ce principal. Le réglage `ssl.principal.mapping.rules` permet de ne garder que le `CN`.

### Bonus 3 — Pour le projet Vélib

Le projet final fait intervenir plusieurs applications : un collecteur qui interroge l'API JCDecaux et écrit l'état des stations, des applications de traitement de flux, un connecteur vers PostgreSQL, un tableau de bord. Pour chacune, définissez un compte et la liste **minimale** de ses ACL. Quelles conventions de nommage des topics et des groupes permettraient d'utiliser des ACL par préfixe ?

---

*Fin des ateliers. La suite : **le projet final — les stations de vélos JCDecaux en temps réel**.*

---

*Auteur : Dr. Ing. Maher HENI — © 2026, tous droits réservés. Toute modification, tout partage ou toute utilisation nécessite l'autorisation écrite de l'auteur.*
