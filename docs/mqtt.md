# Sécurité MQTT et provisionnement des Porteurs

Mosquitto utilise le plugin dynamic-security, sans accès anonyme, **en TLS sur le port 8883
uniquement** (aucun port 1883 n'est ouvert), avec persistance dans le volume `mqttdata`. L'image est figée par digest sur la version 2.1.2 testée.
La substitution `%u` est prise en charge par cette version ; ne pas la remplacer par
une ancienne image 2.0 sans vérifier ses capacités.

## Identités et droits

| Identité | Publication | Abonnement et réception |
| --- | --- | --- |
| Code du Porteur | `porteurs/%u/telemetry`, `porteurs/%u/commandes/ack` | `porteurs/%u/commandes` |
| telemetry-service | `simulateur/pannes` (démonstrations) | `porteurs/+/telemetry` |
| commande-service | `porteurs/+/commandes` | `porteurs/+/commandes/ack` |
| simulateur | aucune | `simulateur/pannes` |
| parc-service | contrôle dynamic-security | réponses du contrôle dynamic-security |

Les accès non accordés sont refusés, y compris la réception. Le compte MQTT
`simulateur` n'a pas de droit sur la télémétrie ou les commandes des Porteurs.
Le simulateur utilise une connexion par Porteur, avec son code et son mot de passe,
pour les mesures, la lecture des commandes et les accusés.

Le récepteur vérifie aussi que le code dans le corps de la télémétrie correspond
au topic autorisé, pour empêcher l'usurpation via un message publié sur son propre topic.

## Secrets et premier démarrage

Depuis la racine, sous PowerShell :

```powershell
./infra/mosquitto/generer-secrets.ps1            # secrets dans .env
pip install cryptography                          # une seule fois
python infra/mosquitto/generer-certificats.py     # CA + certificat du broker dans infra/mosquitto/certs/
docker compose up --build -d
```

Le script génère des secrets aléatoires dans `.env`, sans les afficher ni écraser
un fichier existant. `.env` est ignoré par Git ; `.env.example` décrit les variables.
Sur un autre système, fournir les mêmes variables avec des secrets aléatoires
d'au moins 24 caractères ; `MQTT_CLE_CHIFFREMENT` représente exactement 32 octets
aléatoires encodés en Base64.

L'initialisation (`infra/mosquitto/initialiser.py`, avant le broker, à chaque `docker compose up`) crée les
comptes de service et les rôles/ACL (définis dans `infra/mosquitto/roles.json`). Les lancements suivants **ne
réécrivent le fichier que si quelque chose a changé** :

- un mot de passe de service modifié dans `.env` **met à jour le compte existant** (message
  « Compte de service mis à jour », sans afficher de secret) ; le broker ne refuse plus de démarrer ;
- une modification de `roles.json` met à jour les rôles/ACL sans effacer le volume ;
- les comptes des Porteurs ne sont jamais touchés ;
- si les certificats TLS manquent, l'initialisation s'arrête avec un message qui indique la commande à lancer.

Si le fichier est réécrit alors que le broker tourne déjà, le recréer pour qu'il le relise :
`docker compose up -d --force-recreate mqtt-initialisation mosquitto`.

`SIMULATEUR_CLIENT_SECRET` est également injecté dans Keycloak et dans le simulateur.
Un realm neuf lit ce secret depuis son environnement pendant l'import.

Pour un realm **déjà importé**, recréer le conteneur Keycloak avec son nouvel
environnement, puis exécuter le script idempotent sans effacer le volume :

```powershell
docker compose up -d keycloak
Get-Content infra/keycloak/activer-identifiants-mqtt.sh | docker exec -i ps-keycloak bash
```

Les Porteurs existants reçoivent automatiquement des identifiants lors de la
réconciliation. Ils ne sont pas réaffichés aux administrateurs. Un Porteur retiré
est révoqué, sans génération de nouveau secret.

## Cycle de vie et confidentialité

`parc-service` génère 32 octets aléatoires par Porteur. Le POST de création renvoie
`motDePasseMqtt`, avec `Cache-Control: no-store`. L'administrateur le voit une seule
fois dans l'interface et peut effacer cet affichage. Ni les listes, ni les fiches,
ni les modifications ne renvoient ensuite ce champ.

Le secret est stocké chiffré en AES-256-GCM dans `parc.identifiant_mqtt`, avec un nonce
aléatoire et le code comme donnée authentifiée. Il est distinct des DTO publics
de lecture et des contrats Kafka. Les objets sensibles masquent leur `toString()`.
Ne jamais journaliser les corps HTTP de provisionnement, les commandes de contrôle
MQTT, les réponses internes, ni les options de connexion ; ne pas activer le traçage
des charges sensibles. Aucun mot de passe ne passe dans les événements Kafka.

L'unique lecture ultérieure est `GET /interne/mqtt/porteurs/{code}`, directement sur
parc-service : rôle `IDENTIFIANTS_MQTT`, claim `azp=simulateur` et
`preferred_username=service-account-simulateur` sont tous requis. Le client Keycloak
est confidentiel, avec service account et client_credentials ; les connexions
interactives et le password grant sont désactivés. Aucun utilisateur métier,
y compris ADMIN, n'accède à cette ressource. Elle est hors des routes gateway,
qui refuse explicitement `/interne/**` et `/api/parc/interne/**`.

### Création immédiate et réconciliation par écarts

Le compte du broker est créé **juste après le commit** de l'ajout d'un Porteur (la réponse du POST correspond déjà
à un compte utilisable, sauf si le broker est indisponible : le tour suivant le crée). `ReconciliationMqtt` ne fait
ensuite que ce qui diffère :

- **tour complet** au démarrage (et à la demande, voir plus bas) : rôles/ACL, rechiffrement des secrets
  avec la clé courante, liste des comptes du broker en **une seule requête**, création des comptes manquants,
  révocation des comptes de Porteurs retirés ;
- **tours suivants** (toutes les 10 s, `mqtt.provisionnement.periode-ms`) : uniquement les écarts, c'est-à-dire un
  compte attendu mais inconnu, ou un compte connu d'un Porteur retiré. Quand rien n'a changé, **aucun appel n'est
  fait au broker** ;
- une seule connexion d'administration est ouverte et réutilisée (rouverte si elle tombe) ; aucun verrou de
  ligne n'est tenu pendant un appel au broker ;
- un compte déjà aligné n'est pas réécrit (le broker coupe la session d'un client dont le mot de passe est
  modifié) : l'état « aligné » est mémorisé dans `identifiant_mqtt.alignee`. Plus aucune empreinte du secret
  n'est écrite sur le broker.

### Resynchroniser les ACL et les rôles

`POST /api/parc/mqtt/resynchronisation` (ADMIN) réapplique `roles.json` sur le broker **en marche** (ajout des ACL
manquantes, retrait des ACL en trop, jamais de « tout effacer puis réécrire » : le rôle d'administration perdrait
le droit d'administrer en cours de route), rechiffre les secrets et recrée les comptes absents. `?forcer=true`
réaligne aussi les mots de passe de tous les comptes (les sessions ouvertes sont alors coupées). La réponse donne le
nombre de comptes alignés, de comptes révoqués et de secrets rechiffrés. `roles.json` existe en deux exemplaires
identiques (`infra/mosquitto/` pour l'initialisation, `parc-service/src/main/resources/mqtt/` pour la
resynchronisation) ; un test vérifie qu'ils restent égaux.

Le retrait et la suppression physique attendent la confirmation de suppression
du compte broker ; cela coupe aussi ses connexions existantes. Si le broker est
indisponible, l'opération répond 503 et la transaction est annulée. Le secret
chiffré est effacé au retrait ; une pierre tombale sans secret permet de réessayer
la révocation. Les verrouillages en base sérialisent retrait et réconciliation.
La synchronisation du simulateur ferme aussi les connexions des Porteurs retirés.

La base et la clé de chiffrement doivent être sauvegardées ensemble, dans des
emplacements protégés.

### Rotation de la clé AES

Chaque secret chiffré porte la version de clé (`v1.<nonce>.<chiffré>` ; l'ancien format sans préfixe est lu comme
version 1). Pour changer la clé sans perdre les secrets :

1. générer une nouvelle clé (32 octets en Base64) ;
2. dans `.env` : `MQTT_CLE_CHIFFREMENT=<nouvelle>`, `MQTT_CLE_VERSION=2`,
   `MQTT_CLES_ANTERIEURES=1:<ancienne clé>` ;
3. redémarrer parc-service : le tour complet rechiffre tous les secrets en version 2 (journal : « N secrets
   rechiffrés ») ;
4. une fois la base sauvegardée, retirer `MQTT_CLES_ANTERIEURES`. Un secret resté dans une version dont la clé est
   absente est signalé dans les journaux (sans valeur) et reste récupérable tant que l'ancienne clé est conservée.

Test : `ReconciliationMqttTest.rotationDeCleLesSecretsSontRechiffresEtResteLisibles`. La publication Kafka générale reste sans outbox ;
la réconciliation MQTT ne transforme pas les autres flux en transactions atomiques.

## TLS (port 8883)

`python infra/mosquitto/generer-certificats.py` crée dans `infra/mosquitto/certs/` (ignoré par Git) une autorité
de certification du projet (`ca.crt`, `ca.key`) et le certificat du broker (`serveur.crt`, `serveur.key`) valable
pour `mosquitto`, `ps-mosquitto`, `localhost` et `127.0.0.1`. Mosquitto n'écoute que sur `8883` (TLS 1.2 minimum).
Tous les clients (simulateur, telemetry-service, commande-service, parc-service) se connectent en
`ssl://mosquitto:8883` et ne font confiance qu'à cette CA (variable `MQTT_CA_FICHIER`, montée en lecture seule
dans `/certs/ca.crt`) ; la vérification du nom d'hôte est active.

**Limites assumées :** certificats auto-signés de démonstration, pas de PKI de production, pas d'authentification
mutuelle par certificat client (l'identité reste le couple code/mot de passe). `ca.key` ne doit jamais entrer dans
un conteneur. Renouveler le certificat du broker : `--renouveler`, puis recréer `mosquitto`.

Le broker d'essai isolé (`compose.test.yml`, lié à `127.0.0.1:18884`) reste en TCP clair pour les tests d'ACL ;
il n'est pas joignable depuis le réseau.

## Développement local (applications hors Docker)

L'infrastructure tourne dans Docker (`docker compose -f infra/docker-compose.yml -f infra/docker-compose.dev.yml up -d mosquitto postgres kafka keycloak`, qui republie `8883`), les applications avec `mvn spring-boot:run`.
Valeurs par défaut de développement :

| Variable | Défaut en développement |
| --- | --- |
| `MQTT_BROKER_URL` | `ssl://localhost:8883` |
| `MQTT_CA_FICHIER` | `../../infra/mosquitto/certs/ca.crt` (modules backend), `../infra/mosquitto/certs/ca.crt` (simulateur) |
| `MQTT_PARC_MOT_DE_PASSE`, `MQTT_CLE_CHIFFREMENT` (parc-service) | **aucun** : démarrage refusé avec un message qui nomme la variable |
| `MQTT_UTILISATEUR` / `MQTT_MOT_DE_PASSE` (telemetry, commande, simulateur) | compte du service / **aucun mot de passe** : démarrage refusé avec un message clair |

Il n'y a volontairement **aucun mot de passe par défaut**. Charger `.env` dans le terminal, sans l'afficher :

```powershell
Get-Content .env | ForEach-Object {
    $paire = $_.Split('=', 2)
    if ($paire.Length -eq 2) {
        [Environment]::SetEnvironmentVariable($paire[0], $paire[1], 'Process')
    }
}
```

Parc utilise `MQTT_PARC_MOT_DE_PASSE` et `MQTT_CLE_CHIFFREMENT`.
Pour télémétrie, définir `MQTT_UTILISATEUR=telemetry-service` et
`MQTT_MOT_DE_PASSE` depuis `MQTT_TELEMETRIE_MOT_DE_PASSE` ;
pour commandes, utiliser `commande-service` et `MQTT_COMMANDES_MOT_DE_PASSE` ;
pour le simulateur, utiliser `simulateur` et `MQTT_SIMULATEUR_MOT_DE_PASSE`.
Ne pas afficher ces valeurs dans la console.

## Changer un mot de passe de service

Modifier la variable dans `.env` (au moins 24 caractères), puis, volumes conservés :

```powershell
docker compose up -d --force-recreate mqtt-initialisation mosquitto telemetry-service commande-service parc-service simulator
```

L'initialisation met à jour le compte existant (la variable `MQTT_ROTATION_SERVICE` n'existe plus) et laisse les
comptes des Porteurs intacts. Si le secret Keycloak du simulateur change, recréer Keycloak et rejouer
`activer-identifiants-mqtt.sh` (voir `docs/securite.md`).

## Mise à jour d'une installation existante

Après la mise à jour du dépôt, un conteneur Mosquitto créé avant la sécurité MQTT **ne redémarre plus** avec `docker start` :
la nouvelle `mosquitto.conf` (montée depuis l'hôte) référence des certificats que l'ancien conteneur n'a pas montés. Toujours
passer par `docker compose up -d --build`, après `generer-secrets.ps1`, `generer-certificats.py` et
`infra/appliquer-secrets.ps1` (voir [Sécurité](securite.md)).

## Vérifications reproductibles

Le broker d'intégration est isolé sur `127.0.0.1:18884` :

```powershell
docker compose --env-file .env -f infra/mosquitto/compose.test.yml up -d
# Charger .env comme ci-dessus, puis :
$env:MQTT_TEST_BROKER = 'tcp://localhost:18884'
# Depuis backend :
mvn -pl parc-service '-Dtest=SecuriteBrokerMqttTest,IdentifiantsMqttTest' test
# Depuis la racine :
docker compose --env-file .env -f infra/mosquitto/compose.test.yml down
```

`SecuriteBrokerMqttTest` est ignoré sans `MQTT_TEST_BROKER`. Il vérifie sur le vrai
broker les refus sans mot de passe et avec mot de passe incorrect, les mesures
autorisées, le blocage de TN-SOU-001 vers TN-SFX-002, les commandes et accusés,
l'interdiction d'abonnement aux commandes d'autrui, l'absence de droit télémétrie
du compte simulateur, et la reconnexion refusée après révocation, ainsi que le réalignement d'un mot de passe,
`listClients`, l'idempotence de la resynchronisation des rôles (le compte garde exactement ses droits) et la
réutilisation d'une seule connexion d'administration. Utiliser uniquement ce broker isolé : les tests créent
puis suppriment leurs comptes (TN-SOU-001, TN-SFX-002, TN-SYN-*).

Autres tests : `ReconciliationMqttTest` (compte immédiat, tour sans écart = zéro appel au broker, comptes aligné /
absent / retiré, broker indisponible, rotation de clé, resynchronisation réservée à ADMIN),
`infra/mosquitto/test_initialiser.py` (`python -m pytest infra/mosquitto` : mot de passe modifié, rôles modifiés,
certificats absents), `ReconnexionPorteursTest` côté simulateur (un broker coupé ne bloque aucun autre Porteur,
attente progressive), `CommandeControllerTest` (un accusé reçu sur le topic d'un autre Porteur est rejeté).

Les tests REST vérifient l'affichage unique, le chiffrement, l'absence de secret
dans les lectures et événements, les claims du compte de service, le retrait,
l'effacement du secret et le refus 503 si la révocation échoue. Les tests gateway
vérifient qu'aucun appel interne n'est routé ; ceux du simulateur vérifient les
connexions et identifiants distincts et leur fermeture au retrait.

Les chiffres de la dernière exécution complète sont dans `docs/tests.md`. Limites : TLS auto-signé de
démonstration, sans PKI de production ni certificat client ; aucune conformité BNF4 complète n'est revendiquée.

Référence du protocole de contrôle et des ACL :
[documentation officielle dynamic-security](https://mosquitto.org/documentation/dynamic-security/).

