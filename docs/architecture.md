# Architecture

Projet de fin d'études proposé à Tukhnanutha (filiale TPOT).
Cette première version fait tourner **la chaîne complète de bout en bout**, sans aucun matériel :

```
                     REST (registre, toutes les 30 s)
            +------------------------------------------------+
            v                                                |
Simulateur (Porteurs virtuels) --MQTT--> Mosquitto --> Service Télémétrie --REST /api--------> Frontend Angular
                                                            ^      |                            ^   ^
                                          Kafka « parc »    |      | Kafka « mesures »,         |   | REST /api/alertes, /api/regles
                                                            |      | « statuts »                |   | WebSocket STOMP /ws
                                                            |      v                            |   |
                                                       Service Parc --Kafka « parc »--> Service Alertes --Kafka « alertes »-->
                                                             |                               |
                                                        PostgreSQL (schémas public, parc et alertes)
```

## Contenu

| Dossier | Rôle |
| --- | --- |
| `simulator/` | Spring Boot sans web. Simule les Porteurs **enregistrés dans le service Parc** (relus toutes les 30 s), avec cycle jour/nuit, solaire, éolien, batterie, utilisateurs Wi-Fi, et pannes aléatoires (batterie, écran, réseau). Publie sur `porteurs/{code}/telemetry` et exécute les commandes à distance reçues sur `porteurs/{code}/commandes`. Si le parc est vide au démarrage, y crée le jeu de données initial (24 Porteurs dans 8 villes). |
| `backend/parc-service/` | Spring Boot, port 8083. Gestion du parc (BF2) : registre des Porteurs et de leur cycle de vie, historique des déplacements. Publie chaque événement sur le topic Kafka `parc`. |
| `backend/telemetry-service/` | Spring Boot, port 8081. S'abonne à MQTT, n'accepte que la télémétrie des Porteurs enregistrés et non retirés, enregistre les mesures, calcule le statut technique (EN_SERVICE / DEGRADE / HORS_LIGNE), expose l'API de supervision. Publie chaque mesure sur le topic Kafka `mesures` et chaque changement de statut sur `statuts`. |
| `backend/alert-service/` | Spring Boot, port 8082. Règles d'alerte configurables (en base), cycle de vie des alertes, diffusion temps réel par WebSocket STOMP et sur le topic Kafka `alertes`. |
| `frontend/` | Angular 18, `src/app` en `core/` (authentification, guards, intercepteurs, services API, modèles), `shared/` (carte, courbes) et `features/` (supervision, parc, alertes, regles, commandes, interventions, utilisateurs). Page **Supervision** (alertes en temps réel, tuiles, carte Leaflet, liste filtrable, détail avec courbes et **commandes à distance**), page **Gestion du parc** et page **Règles d'alerte**. Compteur d'alertes et notifications dans l'en-tête. |
| `backend/intervention-service/` | Spring Boot, port 8086. Interventions des techniciens (BF7) : planification, assignation, démarrage, fin avec rapport ; topic Kafka `interventions`. |
| `backend/commande-service/` | Spring Boot, port 8085. Commandes à distance (BF6) : envoi MQTT aux Porteurs, accusés, expiration, historique, suivi temps réel (WebSocket) et topic Kafka `commandes`. |
| `backend/user-service/` | Spring Boot, port 8084. Gestion des comptes (ADMIN) par l'API d'administration de Keycloak, avec un compte de service aux droits limités. |
| `backend/reporting-service/` | Spring Boot, port 8087. Rapports et tableau de bord de la Direction (BF10) : agrégats alimentés par les topics Kafka, indicateurs filtrables, exports PDF et Excel. |
| `backend/gateway/` | Spring Cloud Gateway, port 8080. Point d'entrée unique de l'API et du WebSocket : valide le jeton Keycloak puis route vers les services. |
| `backend/pom.xml` | Pom parent multi-modules des 8 services : versions (Spring Boot 3.3.5, Spring Cloud, Java 21, Paho) et dépendances communes (OAuth2, actuator, tests). |
| `infra/docker-compose.yml` | Lance tout avec une seule commande (Mosquitto, PostgreSQL, Kafka, Kafka UI, Keycloak, la gateway, les sept services, le frontend). `compose.yaml` à la racine l'inclut. |
| `infra/` | Aussi : configuration Mosquitto (`infra/mosquitto/`), realm Keycloak (`infra/keycloak/realm-tukhnanutha.json`), nginx du frontend (`infra/nginx/nginx.conf`), `docker-compose.dev.yml`. |
| `docs/` | Documentation détaillée, par thème. |
