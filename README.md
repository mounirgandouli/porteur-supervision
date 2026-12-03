# Plateforme de supervision des Porteurs — version 0.1

[![CI](https://github.com/mounirgandouli/porteur-supervision/actions/workflows/ci.yml/badge.svg)](https://github.com/mounirgandouli/porteur-supervision/actions/workflows/ci.yml)
![Backend](https://img.shields.io/badge/backend-Java%2021%20%C2%B7%20Spring%20Boot%203.5-6db33f)
![Frontend](https://img.shields.io/badge/frontend-Angular%2018-dd0031)
![Images](https://img.shields.io/badge/images-Trivy%20CRITICAL%20corrigeables%20bloquantes-1904da)
![Qualité](https://img.shields.io/badge/qualit%C3%A9-SonarQube%20local%20(profil%20qualite)-4e9bcd)

Projet de fin d'études proposé à Tukhnanutha (filiale TPOT) : supervision des **Porteurs** (bornes urbaines solaires
et éoliennes avec Wi-Fi et écrans). La chaîne complète tourne de bout en bout sans matériel : un simulateur publie la
télémétrie des Porteurs virtuels, les microservices la traitent (parc, télémétrie, alertes, commandes à distance,
interventions, comptes) et une interface Angular la supervise, derrière Keycloak et une gateway.

## Arborescence

```
backend/            microservices Java (pom parent multi-modules : versions et dépendances communes)
  gateway/            Spring Cloud Gateway, point d'entrée unique de l'API (8080)
  parc-service/       gestion du parc, BF2 (8083)
  telemetry-service/  télémétrie MQTT, statut technique, supervision (8081)
  alert-service/      règles et cycle de vie des alertes, WebSocket (8082)
  user-service/       comptes Keycloak, page Utilisateurs (8084)
  commande-service/   commandes à distance, BF6 (8085)
  intervention-service/ interventions des techniciens, BF7 (8086)
  reporting-service/  rapports et tableau de bord de la Direction, BF10 (8087)
  incident-service/   incidents et SLA, BF11 (8089)
  campagne-service/   campagnes d'affichage, BF12 (8091)
  ia-service/         IA prédictive en Python (FastAPI, scikit-learn), BF8 (8088) — hors du réacteur Maven
frontend/           Angular 18 : src/app/core (auth, guards, intercepteurs, API, modèles),
                    shared (composants réutilisables), features (une fonctionnalité par dossier)
simulator/          simulateur de Porteurs (outil de test, à part du backend)
infra/              docker-compose, Mosquitto, realm Keycloak, nginx
docs/               documentation détaillée
compose.yaml        inclut infra/docker-compose.yml (docker compose depuis la racine)
```

## Démarrage rapide

Prérequis : Docker Desktop. Générer les secrets locaux depuis la racine, sous PowerShell :

```powershell
./infra/mosquitto/generer-secrets.ps1
python infra/mosquitto/generer-certificats.py   # autorité et certificat du broker (MQTT en TLS, port 8883)
```

Le fichier `.env` généré est privé et ignoré par Git. Pour un realm existant, suivre la
[migration MQTT](docs/mqtt.md) avant de démarrer le simulateur.

```bash
docker compose up --build -d     # depuis la racine
```

Ouvrir **http://localhost:4200** et se connecter avec un compte de démo (mot de passe `demo`) :

| Compte | Profil | Page d'accueil |
| --- | --- | --- |
| `admin` | Administrateur | Supervision (tout, dont parc, règles et utilisateurs) |
| `operateur` | Opérateur | Supervision, alertes, commandes, interventions |
| `technicien` | Technicien | Mes interventions |
| `direction` | Direction | Tableau de bord ; espaces de toutes les filiales |
| `resp.tpub` | Responsable TPUB (publicité) | Mes écrans |
| `resp.aerolink` | Responsable AEROLINK (connectivité) | Mon réseau |
| `resp.sphair`, `resp.axgen` | Responsables SPH_AIR, AXGEN (énergie) | Mon énergie |
| `resp.aneo` | Responsable ANEO (météo) | Ma météo |
| `resp.tdc` | Responsable TDC (données) | Mes données |
| `resp.tpot` | Responsable TPOT (exploitation, chef des opérateurs) | Mes opérations |

 Ports publiés : 4200 (interface), 8080 (gateway),
8180 (Keycloak), 8090 (Kafka UI). Arrêter : `docker compose down` (`-v` pour vider les données).

## Documentation

| Document | Contenu |
| --- | --- |
| [Intégration continue et qualité](docs/integration-continue.md) | GitHub Actions, JaCoCo, Trivy, SonarQube, préparation du dépôt GitHub |
| [Architecture](docs/architecture.md) | Schéma d'ensemble, rôle de chaque dossier |
| [Démarrage](docs/demarrage.md) | Docker, mode développement, paramètres |
| [Sécurité](docs/securite.md) | Keycloak, gateway, comptes de démo, droits par rôle, page Utilisateurs |
| [Sécurité MQTT](docs/mqtt.md) | Identité par Porteur, ACL, secrets, migration et tests du broker |
| [Gestion du parc](docs/parc.md) | BF2 : cycle de vie des Porteurs, déplacements, maintenance, retrait |
| [Alertes](docs/alertes.md) | Règles, cycle de vie, temps réel, statut technique |
| [Commandes à distance](docs/commandes.md) | BF6 : commandes, cycle de vie, refus |
| [Interventions](docs/interventions.md) | BF7 : planification, réalisation, lien avec alertes et commandes |
| [Rapports](docs/rapports.md) | BF10 : tableau de bord de la Direction, indicateurs, exports PDF et Excel |
| [IA prédictive](backend/ia-service/README.md) | BF8 : anomalies, autonomie, risque de panne, alertes préventives |
| [Campagnes d'affichage](docs/campagnes.md) | BF12 : annonceurs, campagnes TPUB, diffusion sur les écrans, preuve, rapport PDF |
| [Espaces filiales](docs/espaces.md) | Page d'accueil de chaque responsable de filiale, rapports à la demande et hebdomadaires |
| [Démonstrations](docs/demonstrations.md) | Pannes forcées, échec de commande |
| [API REST](docs/api.md) | API des services Parc, Alertes, Télémétrie |
| [Messages](docs/messages.md) | Message MQTT, topics Kafka |
| [Tests](docs/tests.md) | Lancer les tests (backend, simulateur, frontend) |
| [Feuille de route](docs/feuille-de-route.md) | Prochaines étapes |
