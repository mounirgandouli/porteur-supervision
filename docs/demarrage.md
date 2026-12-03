# Démarrage rapide (Docker)

Prérequis : Docker Desktop.

Avant le premier démarrage, générer les secrets : `./infra/mosquitto/generer-secrets.ps1`
depuis la racine sous PowerShell, puis les certificats TLS du broker MQTT :
`python infra/mosquitto/generer-certificats.py` (voir [MQTT](mqtt.md#tls-port-8883)). Le fichier `.env` reste privé. Les installations
avec un realm existant doivent suivre la [migration MQTT](mqtt.md).

```bash
docker compose up --build        # depuis la racine (compose.yaml inclut infra/docker-compose.yml)
```

Puis ouvrir **http://localhost:4200** et se connecter avec un compte de démo (par exemple `admin` / `demo`, voir
[Sécurité](securite.md)). Au premier démarrage, le simulateur crée les 24 Porteurs
du jeu initial dans le service Parc ;
ils apparaissent sur la carte de supervision dès leur premier message (moins d'une minute).
Une journée simulée dure 5 minutes dans Docker (accélération x288) : on voit les batteries se charger le jour et baisser la nuit.

Ports publiés : **4200** (interface), **8080** (gateway, seule entrée de l'API), **8180** (Keycloak), **8090** (Kafka UI).
Les services et l'infrastructure ne sont joignables que sur le réseau interne de Docker.

Arrêter : `docker compose down` (ajouter `-v` pour vider la base, les événements Kafka et Keycloak, conservés dans les
volumes `pgdata`, `kafkadata` et `keycloakdata`).

## Démarrage en mode développement

Prérequis : Java 21, Maven 3.9, Node.js 20, Docker.

```bash
# 1. Infrastructure (infra/docker-compose.dev.yml republie PostgreSQL, Mosquitto et Kafka sur localhost) et Keycloak
docker compose -f infra/docker-compose.yml -f infra/docker-compose.dev.yml up -d mosquitto postgres kafka keycloak

# 2. Services (un terminal chacun)
cd backend/gateway && mvn spring-boot:run             # port 8080
cd backend/user-service && mvn spring-boot:run        # port 8084
cd backend/commande-service && mvn spring-boot:run    # port 8085
cd backend/intervention-service && mvn spring-boot:run # port 8086
cd backend/reporting-service && mvn spring-boot:run    # port 8087
cd backend/parc-service && mvn spring-boot:run        # port 8083
cd backend/telemetry-service && mvn spring-boot:run   # port 8081
cd backend/alert-service && mvn spring-boot:run       # port 8082
cd simulator && mvn spring-boot:run

# 3. Frontend
cd frontend
npm install
npm start
```

Frontend : http://localhost:4200. `proxy.conf.json` envoie `/api` et le WebSocket `/ws` à la gateway (port 8080),
comme `infra/nginx/nginx.conf` en Docker. Les services joignent Keycloak sur `localhost:8180` par défaut.

## Paramètres

Dans les `application.yml` ou en variables d'environnement :

| Paramètre | Défaut | Effet |
| --- | --- | --- |
| `simulateur.nombre-porteurs` | 24 | Taille du jeu de données initial (créé seulement si le parc est vide) |
| `simulateur.intervalle-ms` | 5000 | Période d'envoi réelle |
| `simulateur.acceleration` | 60 (288 dans Docker) | 60 : une journée simulée en 24 min ; 288 : en 5 min |
| `simulateur.probabilite-panne` (`SIMULATEUR_PROBABILITE_PANNE`) | 0.0005 | Probabilité de panne aléatoire par Porteur et par envoi (0 = aucune) |
| `simulateur.pannes-aleatoires` (`SIMULATEUR_PANNES_ALEATOIRES`) | true | `false` désactive toutes les pannes aléatoires (démonstration) |
| `mqtt.topic-pannes` (simulateur et télémétrie) | simulateur/pannes | Pannes forcées pour les démonstrations |
| `demo.enabled` (télémétrie, `DEMO_ENABLED`) | true | Active la démonstration. À `false` : aucun endpoint `/api/demo`, aucun envoi MQTT, plus d'abonné Kafka `pannes` ni de stockage ou d'affichage des pannes simulées |
| `demo.max-commandes-groupe` (`DEMO_MAX_COMMANDES_GROUPE`) | 200 | Plafond de commandes (Porteurs ciblés × pannes) d'une demande groupée ; au-delà, 409 sans rien envoyer |
| `demo.periode-envoi-secondes` (`DEMO_PERIODE_ENVOI_SECONDES`) | 5 | Durée réelle d'un « envoi » du simulateur (à garder égale à `simulateur.intervalle-ms` / 1000) ; sert à afficher les durées de l'écran de démonstration |
| `simulateur.probabilite-echec-commande` (`SIMULATEUR_PROBABILITE_ECHEC_COMMANDE`) | 0.05 | Part des commandes à distance qui échouent au hasard |
| `interventions.kafka.topic` (simulateur) | interventions | Fin des interventions : réparation du Porteur |
| `interventions.utilisateurs-url` / `alertes-url` / `commandes-url` (interventions) | localhost:8084 / 8082 / 8085 | Vérification du technicien, de l'alerte et de la commande liées |
| `simulateur.duree-redemarrage-ms` | 3000 | Durée d'un REDEMARRER_COEUR avant l'accusé EXECUTEE |
| `commandes.delai-accuse` / `delai-execution` (commandes) | 30s / 2m | Au-delà : EXPIREE |
| `commandes.telemetrie-url` (`COMMANDES_TELEMETRIE_URL`) | http://localhost:8081 | État courant des Porteurs |
| `simulateur.graine` | 2026 | Même graine = même jeu de données initial et même scénario |
| `parc.url` (simulateur, `PARC_URL`) | http://localhost:8083 | Adresse du service Parc |
| `parc.periode-synchronisation-ms` (simulateur) | 30000 | Relecture du registre du parc |
| `parc.kafka.topic` (parc et télémétrie) | parc | Topic des événements du parc |
| `supervision.kafka.topic-mesures` / `topic-statuts` (télémétrie) | mesures / statuts | Diffusion vers le service Alertes |
| `supervision.kafka.topic-alertes` (télémétrie) | alertes | Alertes lues pour calculer le statut DEGRADE |
| `alertes.kafka.topic-*` (alertes) | mesures, statuts, parc, alertes | Topics lus et produits par le service Alertes |
| `spring.kafka.bootstrap-servers` (`SPRING_KAFKA_BOOTSTRAP_SERVERS`) | localhost:9092 | Broker Kafka (`kafka:29092` dans Docker) |
