# Rapport d’analyse complet — porteur-supervision

> Rapport établi à partir de la structure, du code et de la documentation du dépôt. Aucun code applicatif n’a été modifié. Le catalogue ci-dessous recense tous les fichiers du projet hors dépendances installées et artefacts compilés. Chaque entrée décrit le rôle indiqué par son nom et sa couche; les documents fonctionnels existants précisent les règles détaillées.

## 1. Résumé

La plateforme supervise des bornes urbaines autonomes (« Porteurs ») alimentées par énergie solaire et éolienne. Un simulateur remplace le matériel physique. Des microservices Java reçoivent les mesures, gèrent le parc, les alertes, les commandes, les interventions, les comptes et les rapports. Une application Angular sert les écrans aux utilisateurs. Keycloak assure l’authentification et les rôles.

**Technologies :** Java 21, Spring Boot 3.3.5, Maven, Spring Security OAuth2, JPA, PostgreSQL, Kafka, MQTT/Paho, WebSocket STOMP; Angular 18, TypeScript, RxJS, Leaflet, Keycloak JS; Docker Compose, Mosquitto, nginx et Keycloak.

Le dépôt comprend huit modules backend Maven, un simulateur Maven indépendant, un frontend et la configuration d’infrastructure.

## 2. Flux fonctionnel de bout en bout

1. Le simulateur synchronise la liste des Porteurs avec `parc-service`, puis simule leur production énergétique, batterie, Wi-Fi, écran et pannes.
2. Il publie les mesures par MQTT sur `porteurs/{code}/telemetry`; Mosquitto les achemine à `telemetry-service`.
3. `telemetry-service` valide le porteur, conserve les mesures, calcule son statut technique et publie `mesures` et `statuts` sur Kafka.
4. `alert-service` consomme ces événements, applique les règles et diffuse les alertes par Kafka et WebSocket.
5. `commande-service` envoie les commandes distantes via MQTT et suit leurs accusés et résultats. `intervention-service` gère l’affectation et le travail des techniciens.
6. `reporting-service` consomme les événements Kafka, les agrège dans son propre schéma et calcule les indicateurs et exports PDF/Excel.
7. Le navigateur s’authentifie auprès de Keycloak. Les appels `/api` et `/ws` passent par nginx puis la gateway, qui valide le jeton et route vers le service.

```text
Simulateur --MQTT--> Mosquitto --> telemetry-service --Kafka--> alert-service
    |                                      |                         |
    +--REST registre--> parc-service ------+--Kafka parc------------+
                                               Kafka --> reporting-service
Angular --> nginx --> gateway --> services
commande-service --MQTT--> Porteur simulé
intervention-service --Kafka--> alert-service / simulateur / reporting
```

## 3. Responsabilités

| Composant | Fonction |
|---|---|
| `gateway` | Entrée API/WebSocket, validation JWT et routage. |
| `parc-service` | Registre, cycle de vie, déplacements, maintenance et retrait. |
| `telemetry-service` | Réception MQTT, mesures, statut courant, statistiques et démos de panne. |
| `alert-service` | Règles, cycle de vie et diffusion des alertes avec filtrage par droits. |
| `user-service` | Gestion des comptes Keycloak par les administrateurs. |
| `commande-service` | Validation, envoi et suivi des commandes à distance. |
| `intervention-service` | Planification, assignation, réalisation et clôture des interventions. |
| `reporting-service` | Ingestion Kafka, agrégats, indicateurs et exports. |
| `simulator` | Modèle virtuel des Porteurs et exécution de la télémétrie, des commandes et réparations. |
| `frontend` | Pages Angular, authentification, appels API, graphiques et notifications. |
| `infra` | Conteneurs et configurations de Kafka, Mosquitto, Keycloak et nginx. |

## 4. Comment lire le code

Dans les services Java, `domaine` contient les modèles et règles métier; `service` orchestre les cas d’usage; `web` expose HTTP/WebSocket, CORS et erreurs; `dto` contient les objets échangés; `depot`/`stockage` gère l’accès aux données; `securite` configure les rôles et périmètres; `kafka`, `mqtt`, `evenement` et `diffusion` adaptent les messageries. Les fichiers `*Properties` lient la configuration. `src/test` contient les tests et doubles de test.

Dans Angular, `core` regroupe modèles, auth, permissions, intercepteur et clients API; `features` les pages par fonction; `shared` les composants réutilisés. Les fichiers `.ts`, `.html` et `.css` portent comportement, gabarit et style; `.spec.ts` est un test.

## 5. Sécurité et points d’attention techniques

- Keycloak émet les jetons. La gateway et les services vérifient les jetons et les droits; le masquage d’un bouton côté interface ne remplace pas la vérification backend.
- Plusieurs contrats Kafka/MQTT sont recopiés chez producteurs et consommateurs. Un changement de message doit être coordonné de chaque côté.
- La documentation du projet relève l’absence d’outbox transactionnelle: l’écriture locale et la publication Kafka ne forment pas une transaction atomique.
- Les schémas SQL sont actuellement gérés par Hibernate (`ddl-auto`); le dépôt ne contient pas encore de migrations Flyway.
- Les identifiants et réglages de démonstration de l’infrastructure sont destinés à l’environnement local.

## 6. Exécution et documents métier

Le démarrage documenté est `docker compose up --build -d` à la racine. Interface: `http://localhost:4200`; gateway: port `8080`; Keycloak: `8180`; Kafka UI: `8090`.

- `docs/architecture.md`: composants et échanges.
- `docs/demarrage.md`: exécution et paramètres.
- `docs/securite.md`: identité, rôles et droits.
- `docs/parc.md`, `docs/alertes.md`, `docs/commandes.md`, `docs/interventions.md`: règles métier opérationnelles.
- `docs/rapports.md`: indicateurs et exports.
- `docs/api.md`, `docs/messages.md`: contrats REST, MQTT et Kafka.
- `docs/tests.md`, `docs/demonstrations.md`, `docs/feuille-de-route.md`: tests, scénarios de démo et évolutions prévues.

## 7. Catalogue exhaustif des fichiers

Le catalogue des fichiers suit ce rapport dans `docs/rapport-analyse-complet-inventaire.md`. Il recense chaque fichier présent dans le dépôt hors dossiers de dépendances et de compilation.
