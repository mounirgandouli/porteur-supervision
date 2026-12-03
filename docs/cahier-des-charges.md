# Cahier des charges — Plateforme de supervision des Porteurs

Oct 29, 2026 · @Abla

Projet de fin d'études proposé à Tukhnanutha (filiale TPOT) : une plateforme web 100 % logicielle qui supervise en temps réel un parc de Porteurs simulés, détecte les anomalies et pilote les opérations.

## Étude de l'existant

Le concept général existe déjà à l'étranger ; ce qui est nouveau ici, c'est son adaptation au modèle multi-filiales du Porteur et l'approche par jumeau numérique.

| Solution existante | Ce qu'elle fait | Limite par rapport au besoin de Tukhnanutha |
| --- | --- | --- |
| [Innogy Smart Poles](https://invidis.de/en/story/more-than-just-light/) (Allemagne) | Poteaux avec Wi-Fi, affichage et capteurs, plus un CMS pour gérer le contenu des écrans | Centrée sur le contenu des écrans, propriétaire, non adaptée à un parc partagé entre plusieurs filiales |
| [D-Link Smart Pole](https://www.dlink.com/en/for-industry/application/smart-city/smart-pole) | Matériel réseau pour poteaux intelligents, avec la gestion à distance présentée comme le défi principal | Solution matérielle réseau, pas une plateforme de supervision métier |
| [Unilight Smart Pole](https://en.unilight.ru/?p=436) (Russie) | Supervision et gestion depuis une seule fenêtre : éclairage, Wi-Fi, météo | Orientée éclairage routier, sans énergie hybride ni publicité mesurée |
| [Plateformes IoT génériques](https://www.thinkitive.com/case-studies/data-center-infrastructure-management-operated-data-centres.html) (Spring, Angular, MQTT, Kafka) | Gestion d'objets connectés quelconques | Génériques : pas de modèle Porteur, pas de vision par filiale |

Aucune solution trouvée ne combine les quatre éléments propres à ce projet :

- **Multi-filiales** : chaque cœur du Porteur appartient à une filiale différente (AEROLINK, TPUB, ANEO, SPH-AIR/AXGEN, TPOT, TDC), avec une vue et des droits par filiale.
- **Jumeau numérique** : un simulateur de parc permet de concevoir et tester toute la plateforme avant le premier Porteur physique.
- **Énergie hybride solaire + éolien** avec prévision de l'autonomie par IA.
- **Souveraineté** : déploiement prévu sur le cloud souverain du groupe (TDC) et interface en français et en arabe.

La recherche a porté sur des solutions commerciales ; une vérification auprès de Nuthora Edu reste utile pour exclure un sujet de PFE interne similaire.

## Contexte, problématique et objectifs

Tukhnanutha va déployer des Porteurs qui réunissent sept fonctions fournies par six filiales ; sans plateforme de supervision, le parc ne peut pas être exploité.

**Contexte** : le Porteur est la cellule standard du groupe. Il porte une connexion Internet et la transmission (AEROLINK), un écran publicitaire (TPUB), une fonction météo (ANEO), une fonction énergie (SPH-AIR + AXGEN), la supervision (TPOT) et le stockage et contrôle (TDC). Il existe en quatre types : A (écran 360°), B (double écran), C (écran simple) et D (infrastructure).

**Problématique** : comment surveiller en temps réel un parc de Porteurs dispersés, détecter et anticiper les pannes, et donner à chaque filiale la vue de son propre service, alors qu'aucun Porteur physique n'est encore disponible pour le développement ?

**Objectifs** :

1. Collecter en temps réel la télémétrie de chaque Porteur (énergie, réseau, écran, météo, état matériel).
2. Visualiser le parc sur une carte et dans des tableaux de bord par filiale.
3. Générer des alertes selon des règles configurables, puis les suivre jusqu'à leur résolution.
4. Prédire les pannes et l'autonomie énergétique grâce à un module d'IA.
5. Envoyer des commandes à distance (redémarrage, mode économie, changement de contenu).
6. Fournir un simulateur de parc qui remplace le matériel pendant tout le projet.
7. Livrer une architecture microservices conteneurisée, sécurisée et supervisée.

## Acteurs du système

Cinq acteurs humains et deux acteurs système interagissent avec la plateforme.

| Acteur | Type | Rôle |
| --- | --- | --- |
| Administrateur | Humain | Gère les utilisateurs, les rôles, les filiales, les types de Porteurs et les paramètres globaux |
| Opérateur de supervision (TPOT) | Humain | Surveille tout le parc, traite les alertes, envoie les commandes à distance |
| Responsable de filiale | Humain | Consulte uniquement le cœur de sa filiale (ex. TPUB : écrans ; AEROLINK : réseau) et ses indicateurs |
| Technicien terrain | Humain | Reçoit les interventions assignées, met à jour leur statut |
| Direction | Humain | Consulte les tableaux de bord consolidés (disponibilité, énergie, audience) |
| Porteur (réel ou simulé) | Système | Envoie sa télémétrie et exécute les commandes reçues |
| Moteur d'IA | Système | Analyse l'historique, détecte les anomalies et prédit les pannes |

### Rôles et droits d'accès

Chaque utilisateur se connecte via Keycloak et reçoit un rôle unique ; un responsable de filiale porte en plus l'attribut de sa filiale. Il n'y a pas d'inscription publique : seul l'administrateur crée les comptes.

| Rôle | Exemple de situation | Ce qu'il fait dans la plateforme |
| --- | --- | --- |
| ADMIN | L'administrateur ajoute le Porteur installé hier à Sfax et crée le compte d'un nouvel employé. | Gère le parc, les règles d'alerte et les utilisateurs ; accès complet. |
| OPERATEUR | Une opératrice TPOT reçoit l'alerte « batterie faible » sur TN-SOU-001, l'acquitte et décide d'envoyer un technicien. | Supervise tout le parc, traite les alertes, utilise les pannes de démonstration ; consulte le parc sans le modifier. |
| RESPONSABLE\_FILIALE | Le responsable TPUB voit uniquement les écrans éteints, sans être dérangé par les alertes batterie ou réseau. | Consulte la supervision et les seules alertes de sa filiale (TPUB : écran ; AEROLINK : débit et hors ligne ; SPH-AIR et AXGEN : batterie). |
| TECHNICIEN | Un technicien consulte la carte pour localiser le Porteur à réparer ; il recevra ses missions avec le module Interventions. | Consulte la supervision ; gérera ses interventions (BF7). |
| DIRECTION | La directrice consulte le nombre d'alertes du mois et la disponibilité du parc pour décider d'un investissement. | Consulte les tableaux de bord et les statistiques, en lecture seule. |

| Action | Admin | Opérateur | Resp. filiale | Technicien | Direction |
| --- | --- | --- | --- | --- | --- |
| Voir la supervision | Oui | Oui | Oui | Oui | Oui |
| Gérer le parc | Oui | Lecture | Lecture | Non | Non |
| Modifier les règles d'alerte | Oui | Non | Non | Non | Non |
| Voir les alertes | Toutes | Toutes | Sa filiale | Non | Statistiques |
| Acquitter ou résoudre une alerte | Oui | Oui | Non | Non | Non |
| Pannes de démonstration (BF9) | Oui | Oui | Non | Non | Non |
| Voir les incidents (BF11) | Tous | Tous | Sa filiale (TPOT : tous) | Les siens | Tous |
| Acquitter, résoudre un incident, créer une intervention depuis un incident | Oui | Oui | Non | Non | Non |
| Régler les délais SLA | Oui | Non | Non | Non | Non |
| Gérer les campagnes d'affichage (BF12) | Oui | Non | Sa filiale si TPUB | Non | Non |
| Lire les campagnes et leurs résultats (BF12) | Oui | Lecture | TPUB seulement | Non | Lecture |
| Recevoir l'escalade (e-mail et notification) | Non | Rappel | Niveau 1 (TPOT) | Non | Niveau 2 |
| Gérer les utilisateurs | Oui | Non | Non | Non | Non |

Les paramètres du simulateur (taille du parc, accélération, probabilité de panne) relèvent de l'administrateur et sont définis dans la configuration de déploiement.

## Besoins fonctionnels

Les besoins sont regroupés en douze modules, chacun correspondant à un microservice ou à un écran principal.

| Code | Module | Besoins |
| --- | --- | --- |
| BF1 | Authentification et droits | Connexion sécurisée, gestion des utilisateurs et des rôles, restriction des données par filiale |
| BF2 | Gestion du parc | CRUD complet des Porteurs : ajouter, modifier, déplacer, mettre en maintenance, retirer ; gérer ses sept cœurs (détail ci-dessous) |
| BF3 | Télémétrie | Recevoir les mesures en continu, les stocker en historique, consulter l'état temps réel et les courbes d'un Porteur |
| BF4 | Carte et tableaux de bord | Carte du parc avec statut coloré, filtres par ville, type et filiale, tableaux de bord par filiale et consolidé |
| BF5 | Alertes | Définir des règles (seuils, absence de signal), générer, notifier, acquitter et clôturer les alertes, avec historique |
| BF6 | Commandes à distance | Redémarrer un cœur, activer le mode économie d'énergie, planifier un contenu d'écran, suivre l'exécution |
| BF7 | Interventions | Créer une intervention depuis une alerte, l'assigner à un technicien, suivre son statut |
| BF8 | IA prédictive | Détecter les anomalies, prédire l'autonomie de la batterie et le risque de panne, expliquer la prédiction |
| BF9 | Simulateur de parc | Générer N Porteurs virtuels, régler la fréquence d'envoi, injecter des pannes (batterie, réseau, écran) pour les démonstrations |
| BF10 | Rapports | Exporter en PDF ou Excel la disponibilité, la consommation énergétique et les incidents par période |
| BF11 | Incidents, SLA et escalade | Regrouper les alertes d'un Porteur en incidents, suivre des délais d'acquittement et de résolution par priorité, escalader et notifier, mesurer le respect des SLA (détail ci-dessous) |
| BF12 | Campagnes d'affichage TPUB | Créer des annonceurs et des campagnes (visuel, créneaux, écrans ciblés), détecter les conflits, diffuser automatiquement sur les écrans, prouver la diffusion par la télémétrie, signaler les interruptions (incident BF11) et remettre un rapport PDF à l'annonceur (détail : [campagnes](campagnes.md)) |

### BF2 en détail : gestion du parc

Le parc est géré depuis l'interface par l'administrateur ; un Porteur doit être enregistré avant de pouvoir envoyer de la télémétrie.

| Opération | Règle métier |
| --- | --- |
| Ajouter | Saisie du code unique (ex. TN-SOU-012), du type A/B/C/D, de la ville, de la position GPS (clic sur la carte ou saisie) et de la date de mise en service prévue. Statut initial : PLANIFIÉ. Les sept cœurs sont créés automatiquement selon le type (le type D n'a pas d'écran). |
| Modifier | Changement de la ville, du type ou de la date prévue. Le code ne change jamais, car il identifie le Porteur dans MQTT et dans l'historique. |
| Déplacer | Nouvelle position GPS avec motif ; chaque déplacement est conservé dans un historique (ancienne position, nouvelle position, date, auteur). |
| Mettre en maintenance | Le Porteur passe EN MAINTENANCE : ses alertes sont suspendues et il est affiché à part sur la carte. |
| Retirer | Pas de suppression physique : le Porteur passe RETIRÉ et disparaît de la carte, mais ses mesures, alertes et interventions restent consultables. Seul un Porteur PLANIFIÉ jamais connecté peut être supprimé définitivement. |
| Consulter | Liste filtrable (ville, type, statut, filiale) et fiche détaillée avec l'historique des déplacements. |

Règles transverses :

- La télémétrie d'un code non enregistré ou RETIRÉ est rejetée et tracée dans le journal d'audit, ce qui empêche un faux Porteur d'injecter des données.
- Le premier message d'un Porteur PLANIFIÉ le fait passer EN SERVICE automatiquement.
- Le simulateur lit la liste des Porteurs enregistrés : un Porteur ajouté dans l'interface commence à être simulé sans redémarrage.
- Chaque ajout, modification, déplacement ou retrait publie un événement sur le topic Kafka « parc » pour informer les autres services.
- Seuls les administrateurs peuvent ajouter, déplacer ou retirer ; les autres rôles consultent.

### BF5 en détail : alertes et destinataires

Chaque alerte est routée vers le rôle responsable du cœur concerné ; l'opérateur TPOT les reçoit toutes.

| Règle par défaut | Sévérité | Destinataires |
| --- | --- | --- |
| Batterie < 20 % | Majeure | Opérateur TPOT, responsable SPH-AIR / AXGEN |
| Batterie < 10 % | Critique | Opérateur TPOT, responsable SPH-AIR / AXGEN |
| Écran éteint | Majeure | Opérateur TPOT, responsable TPUB |
| Débit < 5 Mbps | Mineure | Opérateur TPOT, responsable AEROLINK |
| Porteur hors ligne | Critique | Opérateur TPOT |

Cycle de vie : OUVERTE → ACQUITTÉE → RÉSOLUE → CLÔTURÉE. Une seule alerte ouverte par Porteur et par règle ; elle se résout automatiquement si la mesure revient dans les seuils. Les règles (seuil, sévérité, activation) sont modifiables depuis l'interface par l'administrateur.

Canaux de notification :

- **Dashboard** : notification en temps réel par WebSocket, pour toutes les sévérités.
- **E-mail** : uniquement pour les alertes critiques, pour éviter la fatigue d'alerte.
- **SMS** : hors périmètre du PFE, prévu dans les perspectives.
- **E-mail d'escalade (BF11)** : en plus des alertes critiques, chaque palier d'escalade d'un incident (rappel, niveau 1, niveau 2) envoie un e-mail à ses destinataires ; Mailpit sert à la démonstration.

Les autres rôles :

- **Technicien terrain** : ne reçoit pas les alertes, mais les interventions qui lui sont assignées depuis une alerte.
- **Direction** : ne reçoit pas les alertes une par une ; elle consulte les indicateurs (nombre d'alertes par sévérité et par filiale, délai moyen d'acquittement et de résolution).

Chaque alerte n'est diffusée, en temps réel comme dans la liste, qu'aux utilisateurs dont le périmètre l'inclut : un responsable de filiale ne reçoit que les alertes des métriques de sa filiale, le technicien n'a pas accès aux alertes, la direction et l'administration voient tout.

### BF8 en détail : IA prédictive

L'IA anticipe les pannes au lieu d'attendre qu'une règle d'alerte soit franchie ; elle tourne dans un microservice Python (ia-service : FastAPI, scikit-learn, pandas) qui lit la télémétrie sur Kafka.

| Modèle | Type | Entrées | Sortie | Évaluation |
| --- | --- | --- | --- | --- |
| Isolation Forest | Non supervisé | Consommation, production, débit, température, heure simulée | Anomalie et métrique la plus en cause | Précision, rappel, F1 (F1 porté de 0,48 à 0,76 en exigeant aussi un écart net à la normale) |
| Gradient Boosting Regressor (référence : régression linéaire) | Supervisé, régression | Charge, tendance sur 30 min, rapport charge ÷ tendance, consommation, production, heure simulée, type | Heures simulées avant de passer sous 20 % (plafonné à 24 h) | MAE en heures |
| Random Forest Classifier | Supervisé, classification | Score d'anomalie, autonomie prévue, alertes et pannes des dernières 24 h | Probabilité de panne dans l'heure, affichée en score de 0 à 100 | Précision, rappel, F1 |

Règles d'utilisation :

- Les pannes produites par le simulateur servent d'étiquettes pour l'entraînement supervisé ; les modèles sont réentraînés périodiquement et l'administrateur peut forcer un réentraînement.
- Chaque prédiction est accompagnée d'une explication en français tirée des variables les plus importantes (ex. « consommation 2,3 fois supérieure à la normale de nuit »).
- Une alerte préventive (sévérité MINEURE, type PREDICTION) est créée quand l'autonomie prévue passe sous 3 h ou que le risque dépasse 70 ; une seule par Porteur, résolue quand l'autonomie remonte à 4 h ou plus et le risque redescend à 60 ou moins (hystérésis).
- L'alerte préventive est routée vers la filiale de la métrique en cause : batterie et énergie vers SPH-AIR et AXGEN, écran vers TPUB, débit vers AEROLINK, température vers ANEO.
- Les Porteurs en maintenance ou retirés ne sont pas évalués.

| Rôle | Ce qu'il voit de l'IA |
| --- | --- |
| ADMIN | Page « IA » : métriques des modèles, date du dernier entraînement, importance des variables, bouton « Réentraîner » |
| OPERATEUR | Liste « Porteurs à risque », autonomie, score et anomalies dans la fiche d'un Porteur, alertes préventives |
| TECHNICIEN | Score de risque et explication du Porteur dans ses interventions |
| RESPONSABLE\_FILIALE | Prédictions de son métier dans son espace et une phrase dans sa synthèse ; pas d'accès direct à l'API IA |
| DIRECTION | Pannes anticipées, temps gagné avant la panne, 5 Porteurs les plus à risque, phrase dans la synthèse |

L'autonomie et le risque s'expriment en heures simulées ; le temps gagné affiché dans les rapports est en temps réel.

### BF11 en détail : incidents, SLA et escalade

Un incident regroupe les alertes d'un même Porteur et porte la priorité, les délais de prise en charge (SLA) et l'escalade.
Les alertes restent la source technique (BF5) ; l'incident est la vue qu'un opérateur traite. Détail d'exploitation :
[incidents](incidents.md) ; décisions de conception : [PLAN-INCIDENTS](PLAN-INCIDENTS.md).

| Règle | Contenu |
| --- | --- |
| Regroupement | Toutes les alertes d'un Porteur vont dans son dernier incident tant qu'il n'est pas résolu. Une alerte active qui revient sur un incident résolu (pas encore clôturé) le rouvre, avec un compte à rebours complet. |
| Numéro et priorité | Numéro lisible `INC-0042`. Priorité : Critique (alerte critique), Haute (majeure), Moyenne (mineure), Basse (incident composé uniquement d'alertes préventives de l'IA). Elle monte, elle ne baisse jamais. Une alerte préventive ne la change pas ; une alerte réelle du même domaine la remplace. |
| Cycle de vie | Ouvert → Acquitté → En intervention → Résolu → Clôturé. La création d'une intervention depuis l'incident le passe « En intervention » ; la résolution est proposée (jamais automatique), quel que soit le statut y compris Ouvert, dès que les alertes sont résolues (les escalades s'arrêtent) et l'intervention terminée ; clôture automatique 24 h après la résolution si la panne ne revient pas. |
| SLA (temps réel) | Délai d'acquittement et de résolution par priorité, modifiables par l'administrateur : Critique 15 min / 4 h, Haute 30 min / 8 h, Moyenne 2 h / 24 h, Basse 8 h / 72 h. Le compteur restant est visible sur chaque incident et décompte en temps réel (jamais en temps simulé). |
| Escalade | Rappel aux opérateurs à 2/3 du délai d'acquittement ; escalade de niveau 1 au responsable de la filiale TPOT au dépassement du délai d'acquittement ; escalade de niveau 2 à la Direction au dépassement du délai de résolution. Notification dans l'interface (WebSocket privé) et par e-mail (Mailpit pour la démonstration). |
| Indicateurs | Taux de SLA respecté (acquittement et résolution) par priorité, par filiale et par technicien, délais moyens, incidents escaladés : tableau de bord, espaces des filiales, exports PDF et Excel (BF10). |

| Rôle | Ce qu'il voit et fait des incidents |
| --- | --- |
| ADMIN, OPERATEUR | Tous les incidents ; acquittent, résolvent, commentent, créent une intervention ; l'ADMIN règle les SLA. |
| RESPONSABLE\_FILIALE de TPOT | Tous les incidents, en lecture ; reçoit l'escalade de niveau 1. |
| Autres RESPONSABLE\_FILIALE | En lecture, les incidents ayant une alerte de leur domaine et seulement ces alertes (écran : TPUB ; débit et hors ligne : AEROLINK ; batterie : SPH-AIR et AXGEN ; température : ANEO). |
| DIRECTION | Tous les incidents, en lecture ; reçoit l'escalade de niveau 2. |
| TECHNICIEN | Uniquement les incidents liés à ses interventions, avec les motifs mais sans identifiants d'alerte. |

Un incident hors périmètre répond 404. Hors périmètre de la version 1 : pause du SLA (nuit, maintenance), SMS, astreinte, serveur
SMTP de production (Mailpit sert à la démonstration), plusieurs instances du service (verrou et diffusion en mémoire, comme le service Alertes).

## Besoins non fonctionnels

Les cibles ci-dessous sont des objectifs à mesurer pendant les tests, pas des résultats acquis. La colonne « État du code » dit
ce que le dépôt fait aujourd'hui ; elle ne remplace pas une mesure (voir [tests](tests.md)).

| Code | Critère | Exigence | État du code |
| --- | --- | --- | --- |
| BNF1 | Performance | Supporter au moins 500 Porteurs simulés envoyant une mesure toutes les 5 secondes ; afficher une alerte en moins de 3 secondes | Non mesuré (charge de 500 Porteurs prévue en phase 9 des corrections) |
| BNF2 | Scalabilité | Ajouter des instances d'un microservice sans modifier les autres | Non démontré : plusieurs verrous et courtiers STOMP sont en mémoire (une seule instance par service) |
| BNF3 | Disponibilité | Aucune perte de mesure si un service consommateur redémarre (file de messages persistante) | Partiel : Kafka conserve les messages 7 jours et les consommateurs reprennent à leur offset ; MQTT n'est pas persistant côté Porteur et la publication Kafka après validation n'est pas une outbox atomique |
| BNF4 | Sécurité | Authentification OAuth2/JWT, rôles par filiale, communications chiffrées (HTTPS, MQTT sur TLS), journal d'audit | Réalisé : OAuth2/JWT, rôles, filiales, MQTT authentifié avec ACL par Porteur et TLS. Non réalisé : HTTPS du navigateur vers la gateway (HTTP en local), journal d'audit transversal, mTLS interne |
| BNF5 | Maintenabilité | Code modulaire, couverture de tests unitaires d'au moins 70 %, documentation des API (OpenAPI) | Partiel : code modulaire et tests nombreux ; couverture mesurée par JaCoCo (≥ 70 % de lignes dans tous les modules Java et ia-service, frontend 57 % : [tests](tests.md)) ; description OpenAPI générée pour chaque service et servie à l'ADMIN par la gateway ([api](api.md)) ; contrats des messages décrits à la main dans [messages](messages.md) |
| BNF6 | Portabilité | Toute la plateforme démarre avec Docker Compose ; déploiement possible sur Kubernetes | Docker Compose réalisé ; Kubernetes non réalisé |
| BNF7 | Observabilité | Métriques, logs et traces centralisés pour chaque service | Non réalisé : journaux par conteneur et sondes de santé Actuator seulement |
| BNF8 | Ergonomie | Interface responsive, en français et en arabe | Interface en français uniquement ; l'arabe est une perspective |

## Diagramme de cas d'utilisation

&#91;embedded content: cas d'utilisation · 7 acteurs, 11 cas\]

Toutes les actions humaines passent par l'authentification ; le responsable de filiale ne voit que les données du cœur de sa filiale.

## Diagramme de classes

&#91;embedded content: diagramme de classes · 10 classes\]

Chaque cœur est fourni par une filiale, ce qui permet de filtrer toutes les données par filiale. Les mesures sont stockées dans une base de séries temporelles ; les autres classes dans PostgreSQL.

## Diagramme de séquence

&#91;embedded content: séquence · de la mesure à l'acquittement\]

Le Porteur ne parle qu'au broker MQTT ; Kafka découple l'ingestion des services d'analyse, ce qui permet d'ajouter l'IA ou un nouveau consommateur sans toucher à l'ingestion.

## Diagrammes d'états

&#91;embedded content: diagrammes d'états · Porteur et alerte\]

Le statut du Porteur est recalculé à chaque mesure ; une alerte se résout d'elle-même si la mesure revient dans les seuils avant toute intervention.

## Architecture technique

&#91;embedded content: architecture · 8 microservices, 2 entrées\]

Les humains entrent par la gateway (REST et WebSocket), les Porteurs par MQTT. Les services échangent surtout des événements via Kafka ; quelques appels REST synchrones existent, toujours avec le jeton de l'utilisateur ou un compte de service : commande-service lit l'état d'un Porteur dans telemetry-service ; intervention-service interroge user-service, alert-service, commande-service et parc-service ; le simulateur lit le registre de parc-service. Il y a huit microservices métier (parc, télémétrie, alertes, utilisateurs, commandes, interventions, rapports, IA) derrière la gateway.

| Couche | Technologies utilisées | Prévu mais non réalisé (perspectives) |
| --- | --- | --- |
| Frontend | Angular 18 (composants autonomes), Leaflet (carte), graphiques SVG écrits dans le projet, français | Angular Material, ngx-charts, arabe |
| Backend | Java 21, Spring Boot 3.3, Spring Cloud Gateway, Spring Data JPA, Flyway (service interventions) ; adresses des services par le DNS de Docker et variables d'environnement | Eureka, Config Server |
| Sécurité | Keycloak, OAuth2 (PKCE pour le navigateur, client_credentials pour les services), JWT, MQTT authentifié avec ACL et TLS | Limitation de débit (Redis), mTLS interne, HTTPS navigateur |
| Messagerie | Mosquitto 2.1 (dynamic-security, TLS), Apache Kafka en mode KRaft | EMQX |
| IA | Python, FastAPI, scikit-learn (Isolation Forest pour les anomalies, Gradient Boosting pour l'autonomie, Random Forest pour le risque) | |
| Données | PostgreSQL (un schéma par service) | TimescaleDB |
| DevOps | Docker, Docker Compose | Kubernetes, GitHub Actions, SonarQube |
| Tests | JUnit 5, Spring Test et Mockito (Java), Jest (Angular), pytest (IA) | Testcontainers, Cypress, JMeter |
| Observabilité | Sondes de santé Spring Boot Actuator, journaux des conteneurs | Prometheus, Grafana, Loki |

## Sécurité

La sécurité vise une défense en profondeur : chaque couche protège la suivante. La colonne « État » distingue ce qui est
implémenté dans le dépôt de ce qui reste une cible ; ce tableau ne revendique pas une conformité complète à BNF4. Le détail
technique est dans [sécurité](securite.md) et [MQTT](mqtt.md).

| Couche | Mesure | Mise en œuvre visée | État |
| --- | --- | --- | --- |
| Identité | Authentification centralisée | Keycloak, OAuth2, jetons JWT signés à durée de vie courte avec refresh token | Réalisé (PKCE ; émetteur, signature et audience vérifiés par chaque service) |
| Accès | Contrôle par rôle (RBAC) | Rôles administrateur, opérateur, responsable de filiale, technicien, direction ; vérification dans chaque service avec Spring Security | Réalisé, avec tests 401/403 par rôle |
| Accès | Cloisonnement par filiale | Chaque requête est filtrée par la filiale de l'utilisateur ; un responsable ne voit que le cœur de sa filiale | Réalisé (alertes, raisons, interventions, rapports, pannes simulées masquées ; hors périmètre : 404) |
| Entrée | Point d'entrée unique | API Gateway seule exposée ; microservices dans un réseau privé | Réalisé pour les services métier ; la base, Kafka et Mosquitto ne sont publiés qu'en mode développement |
| Entrée | Limitation de débit | Rate limiting sur la gateway (Redis) contre les abus et le déni de service | Non réalisé |
| Entrée | Validation des données | Bean Validation côté backend, requêtes paramétrées JPA contre les injections, en-têtes CORS et CSP | Partiel : Bean Validation, JPA et CORS ; pas de CSP |
| Transport | Chiffrement | HTTPS entre Angular et la gateway ; MQTT sur TLS entre Porteurs et broker | MQTT sur TLS réalisé (CA du projet, clients épinglés) ; HTTPS navigateur non réalisé |
| Transport | Interne | mTLS entre microservices si le temps le permet, sinon réseau Docker ou Kubernetes isolé | Réseau Docker isolé ; pas de mTLS |
| Objets | Authentification des Porteurs | Identifiant et certificat propres à chaque Porteur ; listes de contrôle d'accès MQTT limitant chaque Porteur à ses propres topics | Identifiant et secret aléatoire propres à chaque Porteur (stocké chiffré), ACL par topic ; pas de certificat par Porteur |
| Données | Secrets | Mots de passe et clés hors du code : Kubernetes Secrets ou HashiCorp Vault | Variables d'environnement issues d'un fichier `.env` privé hors du dépôt ; pas de coffre-fort |
| Données | Sauvegarde | Sauvegardes planifiées de PostgreSQL | Non réalisé (volumes Docker nommés ; la clé de chiffrement MQTT doit être sauvegardée avec la base) |
| Données | Souveraineté | Hébergement prévu sur le cloud souverain TDC | Hors périmètre du projet |
| Traçabilité | Journal d'audit | Enregistrement de chaque commande envoyée, alerte acquittée et modification du parc : qui, quoi, quand | Partiel : l'auteur et les dates sont conservés par commande, intervention et alerte ; pas de journal d'audit transversal |
| Chaîne CI/CD | Analyse de vulnérabilités | SonarQube, OWASP Dependency-Check et scan des images Docker (Trivy) à chaque build | Non réalisé |

Les commandes à distance sont l'action la plus sensible : seuls l'administrateur et les opérateurs peuvent les envoyer, chacune
enregistre l'identité de l'émetteur dans son historique de commande.

## Planification et livrables

&#91;embedded content: planification · 6 mois, 12 sprints Scrum\]

Méthodologie Scrum : sprints de deux semaines, démonstration à l'encadrant à chaque fin de mois. Les dates exactes seront fixées avec Nuthora Edu au démarrage du stage.

**Livrables** :

- [ ] Cahier des charges et dossier de conception UML
- [ ] Code source sur Git avec documentation des API (OpenAPI)
- [ ] Simulateur de parc configurable
- [ ] Plateforme déployable avec Docker Compose et Kubernetes
- [ ] Rapport de tests (unitaires, intégration, charge) avec mesures réelles
- [ ] Rapport de PFE et présentation de soutenance

## Plan de recette

Chaque test se fait dans le navigateur avec un compte de démo (mot de passe `demo`) ; il valide un rôle et les besoins fonctionnels qu'il couvre. Mettre à jour la colonne Résultat après chaque passage.

| # | Compte | Espace / page | Étapes | Résultat attendu | BF | Résultat |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | resp.tpub | Mes écrans | Se connecter, lire la synthèse, ouvrir le PDF et l'historique | Arrivée sur « Mes écrans » ; synthèse et conseil sur les écrans ; PDF TPUB ; rapport hebdomadaire présent | BF1, BF4, BF10 | OK |
| 2 | resp.aerolink | Mon réseau | Se connecter, lire la synthèse, exporter le PDF | Uniquement réseau (Porteurs connectés, débit, hors ligne) ; aucune donnée écran ou batterie | BF1, BF10 | À tester |
| 3 | resp.sphair, resp.axgen | Mon énergie | Avec operateur, forcer une panne batterie ; revenir sur resp.sphair | Batterie, production, consommation ; l'alerte batterie apparaît en direct | BF5, BF10 | À tester |
| 4 | resp.aneo | Ma météo | Se connecter, consulter les relevés | Température, humidité et vent par ville ; alertes température seulement | BF10 | À tester |
| 5 | resp.tdc | Mes données | Se connecter, consulter la complétude | Pourcentage de données reçues par Porteur et par ville ; aucune alerte | BF3, BF10 | À tester |
| 6 | resp.tpot | Mes opérations | Se connecter, consulter les indicateurs | Toutes les alertes, délais d'acquittement et de résolution, commandes, interventions par technicien | BF5, BF6, BF7, BF10 | À tester |
| 7 | direction | Tableau de bord | Se connecter, changer la période et la ville, exporter PDF et Excel | Arrivée sur le tableau de bord ; chiffres mis à jour ; synthèse globale dans le PDF | BF10 | À tester |
| 8 | operateur | Supervision | Panne batterie, puis « Redémarrer », puis « Créer une intervention » | La commande échoue ; l'intervention est créée et assignée ; pas d'accès aux rapports | BF5, BF6, BF7, BF9 | À tester |
| 9 | technicien | Mes interventions | Démarrer puis terminer l'intervention avec un rapport | Porteur réparé (batterie 80 %), alerte résolue ; pas de liste des alertes | BF7 | À tester |
| 10 | admin | Utilisateurs | Créer un utilisateur, le désactiver, tenter de s'y connecter | Création réussie ; connexion refusée après désactivation | BF1 | À tester |
| 11 | admin | Gestion du parc | Modifier la ville de TN-SIL-001 en « Siliana » | Ville corrigée partout (carte, listes, rapports) | BF2 | À tester |

Recette de l'IA prédictive (BF8) :

| # | Compte | Page | Étapes | Résultat attendu | Résultat |
| --- | --- | --- | --- | --- | --- |
| 12 | admin | IA | Ouvrir la page, cliquer « Réentraîner » | Métriques affichées (F1, MAE), date d'entraînement mise à jour, importance des variables | OK |
| 13 | operateur | Supervision | Sur un Porteur sain, « Dégradation lente de la batterie », attendre 2 à 5 min | L'autonomie baisse, le risque monte, une alerte préventive apparaît avant l'alerte « Batterie faible » | OK |
| 14 | resp.sphair | Mon énergie | Consulter l'espace pendant le test 13 | Alerte préventive et autonomie prévue visibles dans l'espace | OK |
| 15 | technicien | Mes interventions | Ouvrir une intervention sur le Porteur du test 13 | Score de risque et explication affichés | OK |
| 16 | direction | Tableau de bord | Consulter les indicateurs IA | Pannes anticipées et 5 Porteurs les plus à risque | OK |

Bugs relevés pendant la recette :

- [x] Le nombre de personnes autour des écrans s'affichait avec une décimale (« 462,1 ») : corrigé dans le code (arrondi à l'entier, `Redaction.personnes`, testé) ; à revérifier à l'écran en recette (scénario 20).
- [ ] La carte de « Mes écrans » affiche une bande grise à gauche (fond de carte non chargé) : le composant recalcule déjà sa taille (`invalidateSize`, `ResizeObserver`) mais je n'ai pas pu confirmer visuellement la disparition de la bande ; à vérifier à l'écran (scénario 20).

### Recette de BF11 (incidents, SLA et escalade)

Parcours détaillé avec les libellés de l'interface : [RECETTE-MANUELLE](RECETTE-MANUELLE.md), test 16.

| # | Compte | Page | Étapes | Résultat attendu | BF | Résultat |
| --- | --- | --- | --- | --- | --- | --- |
| 27 | operateur | Incidents | Provoquer une panne batterie critique sur un Porteur sain | Un seul incident INC-xxxx « Critique » regroupe les alertes du Porteur ; compteur d'acquittement 15 min | BF11 | Vérifié de bout en bout le 4 novembre 2026 (essai Kafka, passerelle, base réelle) ; recette à l'écran à faire |
| 28 | operateur, resp.tpot, direction | Incidents, Mailpit | Laisser dépasser les délais (SLA réduits le temps du test) | Rappel (opérateurs), escalade 1 (resp.tpot), escalade 2 (direction) en notification et dans Mailpit ; une seule fois par palier | BF11 | Idem |
| 29 | operateur, technicien | Incidents, Interventions | Acquitter, créer une intervention depuis l'incident, la terminer, résoudre | « En intervention » puis résolution proposée puis « Résolu » ; le technicien voit l'incident avec les motifs seulement | BF11 | Idem |
| 30 | resp.tpub, resp.aerolink, technicien | Incidents | Consulter l'incident de l'étape 27 | tpub ne voit que l'alerte écran ; aerolink et le technicien non assigné reçoivent 404 | BF11 | Idem |
| 31 | direction, resp.tpub | Tableau de bord, Mes écrans | Lire « Incidents et SLA », exporter PDF et Excel | Taux de SLA par priorité, filiale et technicien (pas de technicien pour tpub) | BF10, BF11 | Idem |

### Recette de BF12 (campagnes d'affichage)

Parcours détaillé avec les libellés de l'interface : [RECETTE-MANUELLE](RECETTE-MANUELLE.md), test 17.

| # | Compte | Page | Étapes | Résultat attendu | BF | Résultat |
| --- | --- | --- | --- | --- | --- | --- |
| 32 | resp.tpub | Campagnes | Créer un annonceur, une campagne avec visuel, deux créneaux ; ouvrir une seconde campagne sur les mêmes écrans et le même créneau | « Vérifier les conflits » liste les écrans ; la validation du second brouillon est refusée (409) | BF12 | À tester |
| 33 | resp.tpub, operateur | Campagnes, Commandes | Valider la campagne ; attendre le créneau (heure simulée) | Statut « En cours » ; le contenu des écrans ciblés change (commandes de diffusion visibles) ; retour au contenu par défaut en fin de créneau | BF12, BF6 | À tester |
| 34 | operateur, resp.tpub | Pannes de démonstration, Incidents | Forcer une panne d'écran sur un écran ciblé pendant le créneau | Interruption enregistrée dans les résultats ; incident du Porteur relevé à Haute au moins avec la mention de la campagne | BF12, BF11 | À tester |
| 35 | resp.tpub, admin, direction | Campagnes | Ouvrir les résultats, télécharger le rapport PDF | Heures prévues et diffusées, taux, audience estimée, interruptions ; PDF lisible ; direction lit sans pouvoir modifier, admin gère comme resp.tpub | BF12 | À tester |
| 36 | resp.aerolink, technicien, operateur | Campagnes | Ouvrir `/campagnes`, appeler l'API ; essayer de créer une campagne (operateur) | Pas de menu ; 403 (service interdit à resp.aerolink et au technicien ; création refusée à l'opérateur) | BF12, BF1 | À tester |

## Avenant au cahier des charges — évolutions intégrées au projet

**Version du 2 novembre 2026.** Le présent avenant complète le cahier des charges principal à partir des fonctionnalités ajoutées au projet. Il conserve les besoins d'origine et précise les extensions effectivement réalisées dans les modules BF7 et BF8. Aucun nouveau microservice ni changement d'architecture n'est requis.

### Extension de BF7 — Contrôles préventifs et cycle de vie des équipements

En complément des interventions correctives, un opérateur peut planifier un contrôle préventif indépendant d'une alerte ou d'une prédiction IA. Depuis une alerte préventive (IA) ou un incident qui n'en contient que, le bouton « Planifier une intervention préventive » ouvre le formulaire pré-rempli (Porteur, domaine, alerte et incident liés, texte tiré de la prédiction) ; l'opérateur valide, rien n'est créé automatiquement. Il choisit un ou plusieurs domaines : énergie et batterie, réseau, écran ou capteurs météo. Le technicien assigné démarre l'intervention et, à sa clôture, renseigne pour chaque domaine le résultat **Conforme**, **À surveiller** ou **Réparation nécessaire**, ainsi qu'un rapport obligatoire.

Le suivi d'un équipement est identifié par le couple **Porteur + domaine**. Pour un équipement déjà installé, l'opérateur peut enregistrer la référence, le numéro de série et la date de pose. La plateforme conserve l'historique des contrôles, des rapports et des pièces successives. Trois signalements ou deux contrôles avec réparation nécessaire depuis la dernière pose déclenchent une recommandation de remplacement.

Le remplacement est planifié comme une intervention et déclaré par le technicien lors de sa clôture : référence et numéro de série de la pièce posée sont enregistrés, l'ancienne pièce reste dans l'historique et le compteur de défauts repart de zéro depuis la nouvelle pose. Un contrôle préventif de suivi est ensuite attendu. Un résultat conforme clôt la recommandation avec l'état **Résolue** ; un nouveau résultat signalant un défaut rouvre le suivi.

**Rôles :** l'administrateur et l'opérateur inventorient les pièces déjà installées et planifient les contrôles ou remplacements ; le technicien assigné exécute l'intervention et consigne les résultats et la pièce réellement posée ; la direction et les responsables de filiale consultent les données dans leur périmètre d'accès.

**Limites :** la recommandation ne déclenche pas automatiquement un achat. Le module ne gère pas le stock de pièces. La référence et le numéro de série du remplacement sont déclarés par le technicien dans le compte rendu.

### Précisions apportées à BF8 — Fraîcheur et évaluation des prédictions

Une prédiction expose l'instant de la mesure source, l'instant de calcul, sa durée de validité et son état de fraîcheur. Une prédiction calculée à partir d'une mesure périmée peut rester consultable dans l'historique, mais elle ne déclenche pas d'alerte préventive.

L'évaluation des modèles distingue le jeu synthétique d'amorçage des données issues du simulateur en fonctionnement. Elle complète la séparation chronologique par une période future tenue à l'écart avec un embargo de 24 heures simulées et une séparation par Porteur. Les exemples dont l'issue future n'est pas observable ne sont pas considérés comme des exemples sans panne. Si les volumes ou les classes sont insuffisants, l'évaluation indique qu'elle est indisponible. Les données issues du simulateur ne sont pas présentées comme des mesures de terrain réelles.

### Précisions apportées à BF8 — Silence de l'IA et seuils

Si l'IA ne fournit plus de prédiction fraîche pour un Porteur pendant `IA_SILENCE_MIN` minutes (5 par défaut), son alerte préventive
ouverte passe à « Prédiction indisponible depuis N min (dernier état connu) » ; si le silence dure deux fois plus longtemps, elle
est résolue automatiquement avec ce motif dans l'historique. Une prédiction fraîche rétablit l'état normal. Les seuils de l'alerte
préventive (risque 70, autonomie 3 h) sont deux variables partagées par l'IA et le service Alertes (`IA_SEUIL_RISQUE`,
`IA_SEUIL_AUTONOMIE_H`). Le plancher de lignes réelles de l'entraînement et les métriques par type de panne sont décrits dans la
[documentation du service IA](../backend/ia-service/README.md).

### Sécurité du bus MQTT

Chaque Porteur se connecte avec son code comme identifiant et un secret aléatoire propre, créé par le service Parc, affiché une
seule fois à la création et conservé chiffré. Les droits sont limités à ses propres topics (télémétrie et accusés en publication,
commandes en réception). Les services ont des comptes séparés et le broker n'accepte ni connexion anonyme ni connexion non
chiffrée (TLS). Voir [mqtt](mqtt.md). Cela ne vaut pas conformité complète à BNF4 : pas de certificat par Porteur, pas de HTTPS
navigateur, pas de journal d'audit transversal.

### Planificateur de tournées (aide à la décision)

L'écran des interventions propose, pour une journée, un partage des visites planifiées entre techniciens actifs à partir de la
distance à vol d'oiseau et de la charge du jour. C'est une suggestion et non un ordre : il ne tient compte ni du point de départ,
ni de la durée des visites, ni du trafic. Les interventions assignées à un technicien désactivé ou inconnu sont comptées et
signalées au lieu d'être ignorées. Le jour est calculé dans le fuseau Africa/Tunis.

### Pannes de démonstration

Les administrateurs et opérateurs peuvent forcer dans le simulateur, sur un Porteur ou un groupe (parc, ville, type), une ou
plusieurs pannes cumulables (batterie, dégradation, écran, réseau, capteurs météo, échec de la prochaine commande) avec une
sévérité et une durée. Une demande groupée est plafonnée (200 commandes par défaut). L'outil est désactivable
(`demo.enabled=false`) ; les pannes simulées ne sont visibles que des rôles de supervision. Voir [démonstrations](demonstrations.md).

### Hors périmètre de ces ajouts

Ces compléments ne constituent pas une gestion de stock de pièces, des achats, une affectation automatique des techniciens, ni une preuve matérielle du remplacement. La référence et le numéro de série sont renseignés par le technicien dans son rapport. Les contrôles préventifs sont des opérations métier planifiées ; ils ne sont pas un nouveau modèle d'intelligence artificielle.

### Scénarios de recette ajoutés

| # | Rôle(s) | Scénario | Résultat attendu | État de recette |
| ---: | --- | --- | --- | --- |
| 17 | Opérateur, technicien | Accumuler des contrôles signalant des défauts sur un équipement, planifier le remplacement, puis enregistrer sa référence et son numéro de série à la clôture. | Recommandation de remplacement visible ; nouvelle pièce et date de pose enregistrées ; historique conservé ; compteur de défauts remis à zéro ; contrôle de suivi attendu. | Parcours écran et réseau réalisé manuellement sur TN-SOU-001. |
| 18 | Opérateur, technicien | Après un remplacement, réaliser un contrôle de suivi conforme, puis vérifier la fiche équipement. | État du suivi affiché **Résolue** avec une recommandation de suivi conforme. Un défaut après remplacement doit rouvrir le suivi. | Parcours réseau réalisé manuellement sur TN-SOU-001. |
| 19 | Administrateur, opérateur | Vérifier une prédiction fraîche puis une prédiction issue d'une mesure expirée ; consulter les détails de l'évaluation des modèles. | Seule une prédiction fraîche peut déclencher une alerte préventive ; les évaluations affichent leur source, leur période et leurs volumes observables, ou expliquent pourquoi elles sont indisponibles. | À rejouer lors de la recette BF8. |
| 20 | Direction, responsable de filiale | Vérifier à l'écran les deux défauts de recette : nombre de personnes autour des écrans sans décimale ; carte de « Mes écrans » sans bande grise. | Un entier est affiché ; la carte occupe tout son cadre. | À rejouer. |
| 21 | Administrateur | Tenter une connexion MQTT sans identifiant, puis avec l'identifiant d'un Porteur sur le topic d'un autre Porteur. | Connexion anonyme refusée ; publication sur le topic d'un autre Porteur refusée par les ACL. | Testé automatiquement sur un vrai broker d'essai (`SecuriteBrokerMqttTest`) ; à rejouer en direct. |
| 22 | Administrateur | Créer un Porteur, noter son secret MQTT, recharger la fiche. | Le secret n'est affiché qu'à la création ; les lectures suivantes ne le contiennent pas. | À rejouer. |
| 23 | Opérateur | Lancer une panne groupée sur une ville, puis sur tout le parc avec plusieurs pannes au-delà du plafond. | Pannes appliquées aux Porteurs de la ville (type D ignoré pour l'écran) ; la demande au-delà du plafond est refusée (409) sans rien envoyer. | À rejouer. |
| 24 | Opérateur, responsable de filiale | Après une panne simulée, consulter la fiche d'un Porteur avec les deux comptes. | L'opérateur voit « Pannes simulées actives » ; le responsable de filiale ne les voit pas. | À rejouer. |
| 25 | Opérateur | Planifier plusieurs visites le même jour, ouvrir le planificateur de tournées, désactiver un technicien assigné. | Suggestion de partage ; les interventions du technicien désactivé sont signalées comme écartées. | À rejouer. |
| 26 | Administrateur | Arrêter ia-service plus de 10 minutes alors qu'une alerte préventive est ouverte. | Après 5 min : « Prédiction indisponible depuis N min » ; après 10 min : alerte résolue avec ce motif. | Testé automatiquement ; à rejouer en direct. |

Pour les détails d'utilisation et le contrat API, voir [la documentation des interventions](interventions.md) et [la documentation du service IA](../backend/ia-service/README.md).
