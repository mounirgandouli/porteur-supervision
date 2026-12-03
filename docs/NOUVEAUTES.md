# Nouveautés des 3 derniers jours (31 octobre → 3 novembre 2026)

Relevé fait en lecture seule : aucun fichier du projet modifié, aucun test ni Docker lancé. Seul ce fichier a été créé.

**Comment j'ai trouvé les changements :** fichiers modifiés depuis le 31/10 vers 14 h (date de modification), croisés avec `git status` (104 fichiers modifiés, une soixantaine de nouveaux, rien n'est commité depuis `cb12b22`). J'ai ignoré `target/`, `node_modules/`, `dist/`, `.angular/`, `.idea/`.

**Ce que j'ai lu en détail :** tout le code MQTT/secrets, l'équipement et les contrôles préventifs (BF7), les modules IA nouveaux, les pannes de démonstration, le planificateur de tournées, les diffs des services touchés. **Ce que j'ai seulement survolé :** les écrans Angular de l'IA, `reporting-service` (hors `CalculPredictions`), `modeles.ts`, les docs `docs/*.md`. Mon avis sur ces parties est donc moins sûr, je le dis dans chaque ligne concernée.

**Limite importante :** je n'ai rien exécuté. « Terminé » veut dire « le code est complet et cohérent à la lecture », pas « les tests passent ». Les six `verification-*.log` sont en UTF-16 ; je n'y ai pas trouvé de résultat de build exploitable, sauf `verification-bf8-java.log` (1er novembre, 16 h 37) qui montre **un test en échec** dans `PredictionsRapportTest`. Ce test a été modifié après (17 h 28), rien ne prouve qu'il passe maintenant.

---

## 1. Vue d'ensemble

| # | Élément | Type | État | Note /20 |
|---|---|---|---|---|
| 1 | Sécurité MQTT : comptes par Porteur, ACL, secrets chiffrés, réconciliation | ajout + modification | terminé, risque de charge | 15 |
| 2 | Anti-usurpation de la télémétrie (topic ↔ code du message) | ajout | terminé | 17 |
| 3 | Secrets sortis du dépôt (`.env`, Keycloak, Compose) | modification | partiel | 12 |
| 4 | BF7 : contrôles préventifs et suivi des équipements | ajout | terminé, code lourd | 13 |
| 5 | Planificateur de tournées des techniciens | ajout | terminé, limité | 14 |
| 6 | BF8 : fraîcheur des prédictions | ajout + modification | terminé, un défaut de logique | 13 |
| 7 | BF8 : évaluation honnête des modèles | ajout + modification | terminé | 16 |
| 8 | BF8 : recommandations de maintenance | ajout | terminé | 14 |
| 9 | Pannes de démonstration : groupes, sévérité, capteurs météo, plusieurs pannes à la fois | ajout + modification | partiel (aucun test du groupe) | 12 |
| 10 | Affichage des « pannes simulées » (carte, fiche Porteur) | ajout | terminé | 13 |
| 11 | Documentation : avenant au cahier, AUDIT, `mqtt.md`, README | ajout + modification | partiel (cahier contradictoire) | 12 |
| 12 | Fichiers parasites : logs, PDF en double, copies du cahier | ajout | à nettoyer | 6 |

---

## 2. Détail par élément

### 1. Sécurité MQTT

| Champ | Contenu |
|---|---|
| Ce que ça fait | Le broker Mosquitto refuse les anonymes. Chaque Porteur a son code comme identifiant et un secret aléatoire, avec des ACL qui le limitent à ses propres topics. Les services ont leurs propres comptes. |
| Rôles concernés | ADMIN (voit le mot de passe une seule fois à la création) ; le compte technique `simulateur` ; aucun autre humain |
| Où on le voit | Page « Gestion du parc » (bandeau du mot de passe), `POST /api/parc/porteurs`, `GET /interne/mqtt/porteurs/{code}` (jamais exposé par la gateway) |
| Fichiers principaux | `infra/mosquitto/{mosquitto.conf,initialiser.py,generer-secrets.ps1,compose.test.yml}`, `backend/parc-service/.../mqtt/*` (CoffreMqtt, ProvisionnementMqtt, ReconciliationMqtt, AdministrationDynamique), `IdentifiantsMqttController`, `simulator/.../mqtt/PublicateurMqtt`, `docs/mqtt.md` |
| État | Terminé à la lecture. Non prouvé par un log lisible. |
| Mon avis | **Bien fait sur le fond.** Chiffrement AES-GCM avec le code du Porteur comme donnée authentifiée (impossible d'échanger deux secrets), clé injectée, 32 octets vérifiés au démarrage, secret absent des événements Kafka et des `toString`, `Cache-Control: no-store`. L'endpoint interne exige le rôle, `azp=simulateur` **et** le nom du compte de service ; la gateway le refuse en plus (`denyAll`). Image Mosquitto fixée par empreinte. Cela répond au point 5 de `AUDIT.md`. |
| Problèmes trouvés | 1) **Charge** : la réconciliation tourne toutes les 10 s et, pour chaque Porteur, ouvre une nouvelle connexion MQTT, interroge le broker, la ferme (méthode `synchronized`, délai 5 s) et le fait dans une transaction avec verrou de ligne. Avec 500 Porteurs, un tour ne tient pas en 10 s. 2) Le simulateur reconnecte chaque Porteur dans une méthode `synchronized` avec appel HTTP à parc-service : un broker coupé bloque tous les envois (jusqu'à 5 s × N). 3) Les ACL et rôles ne sont écrits qu'à la **première** initialisation ; modifier `initialiser.py` n'a plus d'effet sans effacer le volume. 4) Changer un mot de passe dans `.env` fait échouer l'initialisation et **empêche tout le broker de démarrer**. 5) Aucune rotation de la clé AES (pas d'identifiant de clé). 6) Pas de TLS : le cahier dit « MQTT sur TLS ». 7) `mqtt.provisionnement.mot-de-passe` et `cle` n'ont pas de valeur par défaut : `mvn spring-boot:run` de parc-service échoue sans `.env`. 8) Le broker garde l'empreinte SHA-256 du secret dans `textdescription`, lisible par qui administre le broker. 9) Un Porteur ajouté n'a son compte broker qu'au prochain tour (2 à 12 s). |
| Correction proposée | Ne réconcilier que les écarts (compte créé/retiré depuis le dernier tour, ou au démarrage) et réutiliser une seule connexion d'administration. Dans le simulateur, sortir la reconnexion du verrou, avec un délai d'attente par Porteur. Prévoir une commande « resynchroniser les ACL ». Ajouter un identifiant de version de clé. Documenter TLS comme perspective. |

### 2. Anti-usurpation de la télémétrie

| Champ | Contenu |
|---|---|
| Ce que ça fait | Un message n'est accepté que si le `porteurCode` du corps correspond au code du topic MQTT. Sans cela, un Porteur authentifié pourrait écrire les mesures d'un autre. |
| Rôles concernés | Aucun (contrôle technique) |
| Où on le voit | Journal de telemetry-service (« identité incompatible avec le topic ») |
| Fichiers principaux | `telemetry-service/.../mqtt/AbonneMqtt.java`, test `IdentiteTelemetrieTest` |
| État | Terminé, avec test ciblé |
| Mon avis | **Très bien.** Petit changement, bon test, et les journaux n'affichent plus le contenu des messages. |
| Problèmes trouvés | Aucun sur ce point. Le même contrôle manque sur les accusés de commande (`porteurs/{code}/commandes/ack`) côté commande-service : à vérifier. |
| Correction proposée | Appliquer la même règle topic ↔ code aux accusés de commande. |

### 3. Secrets hors du dépôt

| Champ | Contenu |
|---|---|
| Ce que ça fait | `.env` ignoré par Git, `.env.example` versionné, script `generer-secrets.ps1`, secret du client Keycloak `simulateur` lu dans l'environnement (`${SIMULATEUR_CLIENT_SECRET}` dans le realm). |
| Rôles concernés | Tous (déploiement) |
| Où on le voit | `docker compose up` : refuse de démarrer si une variable manque (`:?`) |
| Fichiers principaux | `.gitignore`, `.env.example`, `infra/docker-compose.yml`, `infra/keycloak/realm-tukhnanutha.json`, `generer-realm.py`, `activer-identifiants-mqtt.sh` |
| État | **Partiel** |
| Mon avis | Bon début, mais le point 2 de `AUDIT.md` n'est fait qu'à moitié. `.env` est bien ignoré et ne contient pas de valeur dans l'exemple. Aucun secret trouvé dans les logs. |
| Problèmes trouvés | Toujours en clair dans le dépôt : `gestion-utilisateurs-secret-demo` (realm, `generer-realm.py`, `docker-compose.yml`, `user-service/application.yml`, `ajouter-gestion-utilisateurs.sh`), administrateur Keycloak `admin/admin` (Compose et trois scripts), mot de passe PostgreSQL `supervision` dans tout le Compose. Pour un realm déjà importé, l'ancien secret du simulateur reste valide tant qu'on ne lance pas `activer-identifiants-mqtt.sh`. Le script écrit le JSON avec `printf` : un secret contenant `"` ou `\` casserait la requête (les secrets générés sont en Base64, donc sans danger ici). |
| Correction proposée | Mettre les trois autres secrets et le mot de passe admin Keycloak dans `.env` de la même façon. Marquer clairement les comptes de démo `demo` comme tels. Garder la note « secrets de démonstration » de `docs/securite.md`. |

### 4. BF7 : contrôles préventifs et suivi des équipements

| Champ | Contenu |
|---|---|
| Ce que ça fait | L'opérateur planifie un contrôle préventif par domaine (énergie, réseau, écran, météo). Le technicien donne un résultat par domaine (conforme, à surveiller, réparation) et peut déclarer la pièce posée. Trois signalements ou deux réparations depuis la dernière pose recommandent un remplacement, puis un suivi vérifie le résultat. |
| Rôles concernés | ADMIN et OPERATEUR (planifier, inventorier), TECHNICIEN (exécuter), DIRECTION et RESPONSABLE_FILIALE (lecture dans leur périmètre) |
| Où on le voit | Pages « Interventions » et « Mes interventions » ; `GET/POST /api/interventions/equipements`, `POST /api/interventions/{id}/terminer` |
| Fichiers principaux | `intervention-service/.../domaine/{Intervention,EvenementEquipement,PieceRemplacee,DomaineControle,NatureIntervention,...}`, `service/InterventionService`, `service/MiseAJourSchemaEquipements`, `web/InterventionController`, `frontend/.../interventions/*`, `docs/interventions.md` |
| État | Terminé à la lecture ; testé à la main sur TN-SOU-001 d'après l'avenant (tests 17 et 18). |
| Mon avis | **Idée solide et règles métier bien placées dans `Intervention`** (Spring-free, exceptions 409, vérification que pièces et domaines sont cohérents). Le périmètre des responsables de filiale a été étendu aux domaines contrôlés. Mais le service est devenu difficile à relire. |
| Problèmes trouvés | 1) `historiqueEquipements` fait environ 100 lignes de flux imbriqués, avec recalcul complet à chaque appel et une requête de 500 interventions **par équipement** dans `etatSuivi` (coût en N×500). 2) Tout repose sur les 500 interventions les plus récentes (`LIMITE_LISTE`) : au-delà, des contrôles et des suivis disparaissent sans erreur. 3) Quatre surcharges de `terminer` empilées dans `InterventionService`. 4) `MiseAJourSchemaEquipements` exécute du `ALTER TABLE` en dur au démarrage, uniquement sous PostgreSQL, avec un nom de contrainte supposé : c'est un contournement faute de migrations (Flyway est annoncé). 5) `POST /equipements` renvoie directement l'entité JPA, pas un DTO. 6) La vérification « un seul équipement par domaine » est faite par lecture puis écriture, sans contrainte unique : deux requêtes simultanées peuvent créer un doublon. 7) Import dupliqué de `DomaineControle` dans `Demandes`. 8) Le texte du suivi se termine par « intervention # » sans numéro (le numéro est ajouté ailleurs : fragile). 9) Les domaines et les seuils « 3 signalements / 2 réparations » sont écrits en dur. 10) Test d'API pour la lecture et les droits de l'inventaire : non vérifié. |
| Correction proposée | Sortir le calcul du suivi dans une classe Spring-free `SuiviEquipement` testable ; lire les interventions du Porteur directement en base au lieu des 500 dernières ; ajouter une contrainte unique (Porteur, domaine, action initiale) ; remplacer le `ALTER TABLE` par une migration Flyway ; renvoyer un DTO ; mettre les seuils dans `application.yml`. |

### 5. Planificateur de tournées

| Champ | Contenu |
|---|---|
| Ce que ça fait | Pour un jour choisi, propose quel technicien prend les interventions non assignées (celui qui en a le moins), puis ordonne les visites par urgence et par proximité à vol d'oiseau. Les affectations restent à confirmer. |
| Rôles concernés | ADMIN, OPERATEUR (besoin de la liste des techniciens) |
| Où on le voit | Page « Interventions », panneau « Planification assistée des tournées » |
| Fichiers principaux | `frontend/.../interventions/planificateur-tournees.ts` (calcul), `.component.ts` (écran), `.spec.ts` |
| État | Terminé, avec test du calcul |
| Mon avis | **Honnête et bien séparé** : le calcul est une fonction pure testée, et l'écran affiche ses limites (pas de position de départ, pas de durée, pas de trafic). Ce n'est pas de l'optimisation de tournée au sens strict (algorithme du plus proche voisin). À présenter comme « aide à la décision ». |
| Problèmes trouvés | 1) Une intervention assignée à un technicien absent de la liste est **ignorée sans le dire** (`continue`). 2) Tous les techniciens sont candidats, même désactivés ou déjà surchargés ; la « charge » ne compte que les interventions connues dans les 500 dernières. 3) Il n'existe pas dans le cahier : fonctionnalité en plus, à y ajouter. 4) `dateLocale()` suppose le fuseau du navigateur. |
| Correction proposée | Compter et afficher les interventions écartées ; filtrer les comptes désactivés ; ajouter la fonctionnalité à l'avenant. |

### 6. BF8 : fraîcheur des prédictions

| Champ | Contenu |
|---|---|
| Ce que ça fait | Chaque prédiction porte l'instant de la mesure, celui du calcul, une durée de validité (60 s réelles par défaut) et un état ACTUELLE ou PERIMEE. Une prédiction périmée n'est plus publiée ni transformée en alerte préventive. |
| Rôles concernés | ADMIN, OPERATEUR, TECHNICIEN, DIRECTION, RESPONSABLE_FILIALE (selon l'écran) |
| Où on le voit | Page « IA », « Porteurs à risque », fiche Porteur, alertes préventives, rapports |
| Fichiers principaux | `ia-service/ia/fraicheur.py`, `ia/service.py`, `alert-service/.../kafka/PredictionRecue`, `AlerteService`, `FraicheurPredictionTest`, `reporting-service/.../CalculPredictions`, `IA_VALIDITE_PREDICTION_S` (Compose) |
| État | Terminé, un défaut de logique probable |
| Mon avis | **Bon principe**, et le test des limites exactes est bien pensé. Il remplace une fenêtre de 10 min côté rapports par la même règle partout. |
| Problèmes trouvés | 1) Dans `AlerteService`, `if (!p.estActuelle(...)) return;` ignore aussi les prédictions qui devraient **résoudre** l'alerte : une alerte préventive peut rester ouverte si l'IA s'arrête ou prend du retard. 2) Le contrôle compare l'horloge d'alert-service à celle d'ia-service : un décalage d'une minute suffit à tout jeter, sans journal. Un retard de consommation Kafka au-delà de 60 s fait de même. 3) Dans `CalculPredictions`, l'état est forcé à `"ACTUELLE"` après le filtre : à vérifier dans les rapports d'historique, où presque toute prédiction a plus de 60 s. 4) Même validité à régler dans trois services. |
| Correction proposée | Laisser passer la résolution même si la prédiction est périmée (ou résoudre après N minutes sans prédiction fraîche) ; journaliser au niveau debug les prédictions écartées ; tolérance d'horloge de quelques secondes ; une seule source de configuration. |

### 7. BF8 : évaluation honnête des modèles

| Champ | Contenu |
|---|---|
| Ce que ça fait | Sépare le jeu synthétique d'amorçage des données issues du simulateur, évalue dans le temps (avec 24 h simulées d'embargo) et par Porteur exclu, et dit « évaluation indisponible » si les volumes sont insuffisants. |
| Rôles concernés | ADMIN (page « IA ») |
| Où on le voit | Page « IA », `GET /api/ia/modeles` |
| Fichiers principaux | `ia-service/ia/evaluation.py`, `modeles.py`, `service.py`, `verifier_evaluations.py`, `tests/test_validation.py` |
| État | Terminé |
| Mon avis | **Le meilleur élément de ces 3 jours.** Répond directement au point 14 de `AUDIT.md` et à la question probable du jury (« entraîné sur votre propre simulateur »). La mention « le score n'est pas calibré » est correcte. |
| Problèmes trouvés | 1) Le seuil `LIGNES_REELLES_MIN = 300` a été supprimé : le modèle s'entraîne maintenant dès qu'il existe une seule mesure réelle, ce qui peut donner des métriques fragiles (les volumes minimaux de `raison_insuffisance` jouent le rôle de garde-fou). 2) Le point 6 de l'audit (séparer par métrique, bloquer un entraînement simultané) n'est pas fait. 3) `verifier_evaluations.py` est à la racine du service : mieux dans `scripts/`. |
| Correction proposée | Garder un plancher de lignes réelles, documenté ; ajouter les métriques par type de panne ; refuser (409) un second entraînement. |

### 8. BF8 : recommandations de maintenance

| Champ | Contenu |
|---|---|
| Ce que ça fait | Transforme chaque prédiction en conseil (SURVEILLER, INSPECTER, PLANIFIER_INTERVENTION) avec les facteurs, le domaine, et la mention « décision humaine ». |
| Rôles concernés | ADMIN, OPERATEUR, DIRECTION, TECHNICIEN (comme les prédictions) |
| Où on le voit | Fiche Porteur, page « IA », `GET /api/ia/porteurs/{code}` (champ `maintenance`) |
| Fichiers principaux | `ia-service/ia/recommandations.py`, `tests/test_recommandations.py`, `frontend/.../ia/prediction-porteur.component.ts` |
| État | Terminé |
| Mon avis | Simple, déterministe, expliqué : adapté à un PFE. Sans prédiction fraîche, il répond « indéterminé » au lieu d'inventer. |
| Problèmes trouvés | 1) Seuils 70, 40, 3 h, 6 h, 20 %, 10 % écrits en dur et **dupliqués** avec la règle préventive d'alert-service (70 et 3 h). 2) `float(prediction.get("autonomieH", 24))` plante si la valeur est `None` : à vérifier. 3) Un risque supérieur à 40 donne « INSPECTER » alors que l'alerte n'apparaît qu'à 70 : deux seuils pour un lecteur. |
| Correction proposée | Mettre les seuils dans un seul fichier de configuration et gérer `None`. |

### 9. Pannes de démonstration étendues

| Champ | Contenu |
|---|---|
| Ce que ça fait | Panneau de démonstration : panne sur tout le parc, une ville ou un type, avec une ou plusieurs pannes (batterie, dégradation, écran, réseau, capteurs météo, échec de commande), une sévérité (légère, moyenne, critique) et une durée. Bouton de restauration. |
| Rôles concernés | ADMIN, OPERATEUR |
| Où on le voit | Page « Supervision », `POST /api/demo/pannes` et `POST /api/demo/pannes/groupe` |
| Fichiers principaux | `telemetry-service/.../demo/*`, `simulator/.../mqtt/{AbonnePannes,CommandePanne,SeveritePanne}`, `MoteurSimulation`, `PorteurVirtuel`, `Panne`, `frontend/.../supervision/tableau-de-bord.*`, `docs/demonstrations.md` |
| État | **Partiel** : le code est complet, mais je ne trouve **aucun test** du groupe (ni `groupe` dans les tests de telemetry-service ni du simulateur) et aucun log de vérification postérieur. |
| Mon avis | Utile pour la soutenance et cohérent avec BF9. Les droits sont corrects (`/api/demo/**` limité à ADMIN et OPERATEUR). La validation des filtres est bonne. Mais c'est le dernier ajout (3 novembre, midi), le moins vérifié, et il touche quatre modules à la fois. |
| Problèmes trouvés | 1) Aucun plafond : une demande « tout le parc » publie une commande MQTT par Porteur et par panne, sans limite. 2) Un restaurateur « AUCUNE » en groupe n'a pas de test. 3) Le contrôleur transforme **toute** `IllegalStateException` en 503 « Simulateur injoignable » et affiche son message. 4) Le panneau calcule la durée avec `dureeTicks × 5` en dur (la période réelle est configurable). 5) Texte d'interface au tutoiement (« Sélectionne au moins… ») alors que le reste est au vouvoiement. 6) Le contrat `Panne`/`CAPTEURS_METEO` n'est pas encore dans `docs/messages.md` ni dans la liste des contrats ; ia-service ne connaît pas ce type de panne comme étiquette (à vérifier dans `domaine.py`). 7) `demo.enabled` désactive le contrôleur mais pas l'abonné Kafka ni le stockage `pannesSimulees`. |
| Correction proposée | Tests `DemoServiceTest` (portée PARC/VILLE/TYPE, écran sur type D, AUCUNE) et un test du simulateur pour deux pannes simultanées ; plafond de cibles ; messages d'erreur génériques ; durée lue depuis la configuration ; mise à jour des contrats. |

### 10. Affichage des « pannes simulées »

| Champ | Contenu |
|---|---|
| Ce que ça fait | Le simulateur joint à chaque mesure la liste des pannes en cours ; telemetry-service la stocke (et la met à jour via le topic Kafka `pannes`), la carte affiche « Panne simulée : … ». |
| Rôles concernés | Tous les rôles qui voient `/api/porteurs` |
| Où on le voit | Info-bulle de la carte, fiche Porteur, `PorteurDto.pannesSimulees` |
| Fichiers principaux | `telemetry-service/.../domaine/Porteur`, `dto/{PorteurDto,TelemetrieMessage}`, `demo/AbonnePannesSimulees`, `simulator/.../modele/Telemetrie` |
| État | Terminé |
| Mon avis | Pratique pour une démonstration. Cohérent avec le choix d'afficher la vérité du simulateur. |
| Problèmes trouvés | 1) Ce champ est lisible par tous les rôles, y compris un responsable de filiale, et n'a de sens que pour le simulateur : à masquer quand `demo.enabled=false`. 2) Deux écritures concurrentes sur le même Porteur (mesure et événement Kafka) : risque de mise à jour perdue, car aucune version optimiste n'a été relevée. 3) `AbonnePannesSimulees` est un deuxième consommateur du topic `pannes`. |
| Correction proposée | Masquer le champ hors démonstration ; ajouter `@Version` ou ne mettre à jour que par la mesure ; documenter le consommateur. |

### 11. Documentation

| Champ | Contenu |
|---|---|
| Ce que ça fait | Avenant du 2 novembre (BF7 étendu, BF8 précisé, scénarios 17 à 19), `docs/AUDIT.md` (15 points), `docs/mqtt.md`, mises à jour de `securite.md`, `tests.md`, `demarrage.md`, `parc.md`, `api.md`, `messages.md`, `interventions.md`, `demonstrations.md` et `README.md`. |
| Rôles concernés | Lecteurs du jury |
| Où on le voit | `docs/` |
| Fichiers principaux | `docs/cahier-des-charges.md`, `docs/AUDIT.md`, `docs/mqtt.md` |
| État | **Partiel** |
| Mon avis | L'avenant est clair et honnête (« les données du simulateur ne sont pas des mesures de terrain »). `AUDIT.md` est utile. Mais le corps du cahier contredit toujours le code. |
| Problèmes trouvés | 1) Le point 1 de l'audit n'est pas fait : « 8 microservices », Eureka, Config Server, Redis, TimescaleDB, Angular Material, ngx-charts, « les services ne s'appellent pas directement » sont toujours dans le cahier. 2) La phrase « Tant que l'authentification n'est pas en place… » est toujours là. 3) Les deux bugs de recette sont toujours non cochés. 4) Le cahier annonce « MQTT sur TLS » alors que seul l'authentification, les ACL et la persistance sont faits. 5) Le plan de recette n'a pas de ligne pour la sécurité MQTT, les pannes groupées, le planificateur. 6) Les textes sur MQTT et sur les contrats Kafka n'ont pas été mis à jour avec les pannes groupées. |
| Correction proposée | Faire le point 1 de l'audit (une demi-journée). Garder un seul fichier d'instructions, l'autre y renvoie. Ajouter les lignes de recette manquantes. |

### 12. Fichiers parasites

| Champ | Contenu |
|---|---|
| Ce que ça fait | Rien : ce sont des restes de travail. |
| Où on le voit | Racine du dépôt |
| Fichiers principaux | `verification-*.log` (7 fichiers, 0,6 Mo, non ignorés par Git), `output/pdf/` (deux PDF **identiques** de 0,9 Mo), `cahier-des-charges-mounir.md` (copie Markdown du PDF, différente de `docs/cahier-des-charges.md`), `tmp/` (vide) |
| État | À nettoyer |
| Mon avis | Pas dangereux, mais ils sont « non suivis » : un `git add .` les ajouterait. J'ai cherché des mots de passe dans les logs : rien trouvé. |
| Problèmes trouvés | Risque de commit accidentel et de confusion entre trois versions du cahier. |
| Correction proposée | Ajouter `verification-*.log`, `output/` et `tmp/` au `.gitignore` ; supprimer un des deux PDF ; garder une seule version source du cahier. |

---

## 3. Note globale : **14 / 20**

| Critère | Points | Pourquoi |
|---|---|---|
| Valeur pour la soutenance | 4 / 5 | MQTT sécurisé, évaluation honnête de l'IA, avenant clair : ce sont des réponses précises à `AUDIT.md`. |
| Qualité du code | 3,5 / 5 | Bons choix de conception (domaine sans Spring, secrets chiffrés, test d'usurpation). Mais `InterventionService` est devenu illisible et deux boucles (réconciliation, simulateur) ne tiendront pas 500 Porteurs. |
| Sécurité | 3,5 / 5 | Gros progrès sur MQTT. Restent d'autres secrets en clair, pas de TLS, pas de journal d'audit. |
| Tests et preuves | 2 / 3 | Bons tests ciblés (MQTT, usurpation, fraîcheur, évaluation, planificateur) mais pas de preuve de build vert actuel, un échec visible dans un ancien log et aucun test pour les pannes groupées. |
| Cohérence avec le cahier | 1 / 2 | L'avenant est bon, le reste du cahier est resté faux. |

---

## 4. Les 3 problèmes les plus graves à corriger en premier

1. **Aucune preuve que tout passe.** Le dernier journal lisible montre un test en échec (`PredictionsRapportTest`), et le dernier jour de travail (pannes groupées, panneau, `pannesSimulees`) n'a ni test ni log. Lancer la suite complète (Java, Python, Angular) et mettre les chiffres dans `docs/tests.md`, puis ajouter `DemoServiceTest`.
2. **La réconciliation MQTT et le simulateur ne tiennent pas 500 Porteurs.** Une connexion broker par Porteur toutes les 10 s, sous verrou et en transaction, plus des reconnexions dans un bloc `synchronized`. C'est exactement l'objectif BNF1 du cahier. Ne traiter que les écarts et sortir les reconnexions du verrou.
3. **Secrets restants et TLS.** `gestion-utilisateurs-secret-demo`, `admin/admin`, mot de passe PostgreSQL, et aucun TLS MQTT alors que le cahier le promet. Question quasi certaine du jury. Compléter le point 2 de l'audit et reformuler le cahier.

*Juste derrière :* l'alerte préventive qui ne se résout pas quand la prédiction est périmée (élément 6), et le plafond sur les pannes de groupe (élément 9).

---

## 5. À ajouter ou corriger dans le cahier des charges

| Où | À ajouter |
|---|---|
| BF1 / Sécurité | Authentification MQTT par Porteur, ACL, comptes de service séparés, secrets chiffrés en base, endpoint interne réservé au simulateur, mot de passe affiché une seule fois à la création. Dire que **TLS est une perspective**. |
| BF2 | Mot de passe MQTT généré à l'ajout, révoqué au retrait (le broker indisponible bloque l'opération : 503). |
| BF3 | Contrôle topic ↔ code du message ; rejet tracé. |
| BF6 | Corriger : « planifier un contenu d'écran » n'existe pas (changement immédiat seulement). |
| BF7 | Planificateur de tournées (aide à la décision, sans optimisation réelle) ; inventaire initial des équipements. |
| BF8 | Durée de validité réglable des prédictions ; recommandations de maintenance (SURVEILLER / INSPECTER / PLANIFIER) avec décision humaine. |
| BF9 | Pannes de groupe (parc, ville, type), sévérité, durée, capteurs météo, plusieurs pannes à la fois, restauration. Rôles ADMIN et OPERATEUR. |
| Architecture | Remplacer « 8 microservices » par 9, supprimer Eureka, Config Server, Redis, TimescaleDB, Angular Material, ngx-charts de la pile, et reconnaître les appels REST entre services (point 1 de l'audit). |
| Sécurité (tableau) | Retirer ou reformuler « journal d'audit » et « Secrets Kubernetes/Vault » tant qu'ils n'existent pas. |
| Matrice des rôles | Responsable de filiale : espace dédié, pas de supervision globale ; Direction : alertes en lecture. |
| Plan de recette | Lignes pour : connexion MQTT refusée sans identifiant, usurpation de code, panne groupée par ville, planificateur, alerte préventive périmée ; cocher les deux bugs de recette quand corrigés. |
| Généralités | Supprimer la phrase « Tant que l'authentification n'est pas en place… ». |
