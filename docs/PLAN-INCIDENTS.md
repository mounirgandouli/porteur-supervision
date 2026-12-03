# Plan — BF11 : gestion des incidents, SLA et escalade

**Statut : validé le 4 novembre 2026 (les dix décisions du § 12 sont retenues ; la 1 est précisée au § 2.2). Réalisé ; vérification de bout en bout le 4 novembre 2026 (voir [incidents](incidents.md)).**
Ce plan s'appuie sur le code actuel (alert-service, intervention-service, reporting-service, user-service, gateway, frontend) ;
les points qui demandent votre décision sont regroupés au § 12.

## 1. Vue d'ensemble

Un **incident** regroupe les alertes d'un même Porteur qui se produisent à quelques minutes d'intervalle. Il porte la priorité,
les délais contractuels (SLA), le suivi de la prise en charge et l'escalade. Les alertes restent la source technique (BF5) ;
l'incident est la vue « opérationnelle » qu'un opérateur traite.

```
alert-service --Kafka "alertes"--------------> incident-service (schéma « incidents », port 8089, conteneur ps-incidents)
intervention-service --Kafka "interventions"-> incident-service
incident-service --Kafka "incidents"---------> reporting-service (indicateurs SLA)
incident-service --STOMP /ws/incidents /user/queue/incidents--> frontend (changements + notifications d'escalade)
incident-service --SMTP--> Mailpit (démo) / serveur SMTP réel (variables d'environnement)
incident-service --REST (compte de service)--> user-service /interne/destinataires (e-mails, par rôle/filiale)
frontend --REST /api/incidents (jeton)--> gateway --> incident-service
frontend --REST /api/interventions (existant, champ incidentId ajouté)--> intervention-service
```

Principes :
- Nouveau module Maven `backend/incident-service`, mêmes conventions : packages `tn.tukhnanutha.incidents.{domaine,service,web,dto,depot,securite,kafka,diffusion,notification}`,
  `Clock` injecté (`horloge`), publication Kafka après commit, protections contre le rejeu, entités JPA jamais exposées, textes au vouvoiement.
- **Aucun accès direct à la base d'un autre service.** incident-service ne modifie ni les alertes ni les interventions : il les observe (Kafka) et les référence par identifiant.
- **Temps réel uniquement** : tous les délais utilisent l'horloge réelle (jamais `heureSimulee`).
- Le contrat est dupliqué, pas partagé (comme les autres) : `AlerteRecue`, `InterventionRecue` sont des sous-ensembles côté incident-service.

## 2. Règles métier (Spring-free, `domaine/`)

### 2.1 Priorité
| Sévérité de la plus haute alerte **de règle** rattachée | Priorité |
|---|---|
| CRITIQUE | Critique |
| MAJEURE | Haute |
| MINEURE | Moyenne |
| aucune alerte de règle (seulement des alertes préventives IA) | Basse |

La priorité est le maximum sur toutes les alertes rattachées ; **elle ne baisse jamais** pendant la vie de l'incident (sinon un SLA pourrait « reculer »).
Une alerte préventive (`TypeAlerte.PREDICTION`) ne change jamais la priorité d'un incident qui contient déjà une alerte de règle.

### 2.2 Regroupement
- **Règle validée** : une alerte est rattachée au dernier incident du Porteur **tant qu'il n'est pas résolu**, sans limite de durée. Les « 10 minutes » ne servent donc plus au regroupement ; elles restent la tolérance de retard au démarrage du SLA (§ 2.4).
- Un seul incident actif par Porteur à la fois. Le rattachement est idempotent (clé : identifiant d'alerte) et ne régresse pas (une alerte déjà résolue ne redevient pas ouverte sur un rejeu).
- Numéro lisible : dérivé de l'identifiant (colonne identité), format `INC-0042` (au-delà de 9999 : `INC-10000`) ; pas de séquence ni de colonne dédiée.

### 2.3 Cycle de vie
```
OUVERT --acquitter--> ACQUITTE --(intervention créée)--> EN_INTERVENTION --résoudre--> RESOLU --24 h sans retour--> CLOTURE
   \---(intervention créée)---------^                       ^                     |
    \--------------------------------- résoudre (ACQUITTE ou EN_INTERVENTION) ----/
RESOLU --nouvelle alerte du Porteur avant clôture--> OUVERT (réouverture)
```
- `acquitter` : ADMIN/OPERATEUR, depuis OUVERT. Enregistre l'acquéreur et l'instant.
- La création d'une intervention liée (événement Kafka avec `incidentId`) passe l'incident à EN_INTERVENTION ; s'il était OUVERT, il est acquitté implicitement (même instant, acquéreur = créateur de l'intervention).
- `résoudre` : manuelle (ADMIN/OPERATEUR, commentaire ≥ 10 caractères, uniquement depuis ACQUITTE ou EN_INTERVENTION). Le service **propose** la résolution (`resolutionProposee = true`, notification, bandeau) quand toutes les alertes de règle rattachées sont RESOLUE/CLOTUREE **et** qu'aucune intervention liée n'est ouverte (toutes TERMINEE ou ANNULEE, une au moins TERMINEE si une intervention a existé). Jamais de résolution automatique silencieuse.
- `clôture` : tâche planifiée (toutes les minutes), 24 h (configurable) après `resoluLe`, si aucune nouvelle alerte du Porteur n'est arrivée. Idempotente.
- **Réouverture** : une alerte NOUVELLE du Porteur reçue alors que l'incident est RESOLU (pas CLOTURE) le rouvre (OUVERT, compteur `reouvertures` + 1, entrée de chronologie). Après clôture, c'est un nouvel incident. Les échéances SLA sont recalculées depuis l'instant de réouverture ; le dépassement du cycle précédent reste acquis dans l'historique (voir § 2.4).
- Toutes les transitions interdites lèvent `OperationRefuseeException` → 409, comme ailleurs.

### 2.4 SLA
Table `sla_config` (une ligne par priorité), modifiable par ADMIN, valeurs initiales insérées seulement si la table est vide :

| Priorité | Acquittement | Résolution |
|---|---|---|
| Critique | 15 min | 4 h |
| Haute | 30 min | 8 h |
| Moyenne | 2 h | 24 h |
| Basse | 8 h | 72 h |

- Début du compteur (`debutSla`) : instant d'ouverture de la première alerte de règle (première alerte préventive pour une priorité Basse). Si l'événement est reçu avec plus de 10 min de retard (rejeu ou démarrage), `debutSla` = instant de réception, pour ne pas déclencher d'escalade massive sur de vieux événements.
- Échéance d'acquittement = `debutSla` + délai ; échéance de résolution = `debutSla` + délai de résolution. À un changement de priorité, les échéances sont recalculées avec les délais de la nouvelle priorité.
- L'API expose les échéances et le **restant en secondes** calculé par le serveur (`restantAcquittementS`, `restantResolutionS`, négatif = dépassé, null = étape terminée) ainsi que `heureServeur` ; l'interface décompte localement entre deux rafraîchissements.
- SLA acquittement **respecté** = acquitté avant l'échéance ; SLA résolution **respecté** = résolu avant l'échéance. Pas de pause (maintenance, nuit) en v1.

### 2.5 Escalade (calculée par `domaine/PolitiqueEscalade`, exécutée par un `@Scheduled` toutes les 30 s)
| Niveau | Condition | Destinataires |
|---|---|---|
| RAPPEL | incident OUVERT à 2/3 du délai d'acquittement | tous les OPERATEUR (+ ADMIN en copie si demandé, § 12) |
| ESCALADE_1 | incident toujours OUVERT à l'échéance d'acquittement | RESPONSABLE_FILIALE de la filiale TPOT |
| ESCALADE_2 | incident non RESOLU à l'échéance de résolution | DIRECTION |

- Idempotence : table `escalade` avec clé unique (incident, niveau, numéro de cycle d'ouverture) ; un niveau n'est notifié qu'une fois par cycle (une réouverture ouvre un nouveau cycle).
- Chaque notification est enregistrée (`notification`: canal INTERFACE/EMAIL, destinataire, statut, tentative). Un échec d'e-mail est réessayé (3 tentatives, espacées) puis marqué ÉCHEC sans bloquer l'escalade ; l'interface est notifiée dans tous les cas.

## 3. Modèle de données (schéma `incidents`, Hibernate `ddl-auto: update` comme les autres services)

| Table | Contenu principal |
|---|---|
| `incident` | id, numero (unique), porteur_code, statut, priorite, debut_sla, cree_le, acquitte_le/par, resolu_le/par/commentaire, cloture_le, reouvertures, cycle, resolution_proposee, escalade_max, `@Version` |
| `incident_alerte` | incident_id, alerte_id (unique), regle_nom, metrique, severite, type (REGLE/PREDICTION), statut (dernier connu), message, ouverte_le, resolue_le, remplacee (bool) |
| `incident_intervention` | incident_id, intervention_id (unique), technicien, statut, créée/terminée le |
| `evenement_incident` | chronologie : incident_id, instant, type, auteur, détail (texte français) |
| `sla_config` | priorite (clé), delai_acquittement_min, delai_resolution_min |
| `incident_escalade` | incident_id, cycle_ouverture, niveau, declenchee_le (paliers déjà émis, dans l'agrégat) |
| `notification` | escalade_id, canal, destinataire, statut, tentatives, derniere_erreur (sans contenu sensible) |

Entités JPA internes ; `IncidentDto`, `AlerteIncidentDto`, `EvenementDto`, `SlaDto`, `NotificationDto` aux frontières.

## 4. Alertes préventives (IA)

- Une alerte PREDICTION se rattache à l'incident actif du Porteur ; sans incident actif, elle crée un incident de priorité **Basse**.
- Si une alerte de règle arrive sur le **même domaine** (même `Metrique`) alors qu'une préventive de ce domaine est rattachée, la préventive passe `remplacee = true` (ne compte plus, reste affichée « remplacée par l'alerte réelle #N ») et, si l'incident était Basse, la priorité monte et `debutSla` repart de l'alerte réelle.
- Une alerte préventive qui se résout seule (hystérésis de l'IA) ne déclenche aucune escalade ; un incident Basse dont toutes les préventives sont résolues est proposé à la résolution.

## 5. Contrats Kafka

**Lus** (groupes propres, offsets validés, `auto-offset-reset: latest` ; alert-service rediffuse déjà ses alertes actives au démarrage, ce qui amorce un incident-service vide) :
- `alertes` : enveloppe `{type, alerte}` **et** alertes brutes anciennes (comme reporting-service) → `AlerteRecue` (id, porteurCode, metrique, severite, statut, type, message, regleNom, ouverteAt, resolueAt, clotureeAt).
- `interventions` : `InterventionRecue` (id, porteurCode, **incidentId**, alerteId, technicien, statut, dateFin).
- `parc` : seulement pour ignorer/clore proprement les Porteurs RETIRE (facultatif, étape 2).

**Publié** : topic `incidents`, clé = numéro, valeur = `IncidentDto` complet (snapshot) après chaque changement (après commit), avec : numero, porteurCode, ville, statut, priorite, debutSla, échéances, horodatages d'acquittement/résolution/clôture, slaAcquittementRespecte, slaResolutionRespecte, escaladeMax, reouvertures, métriques concernées, techniciens des interventions liées, cycle.
Documenté dans `docs/messages.md`.

**Champ ajouté à un contrat existant** : `incidentId` (nullable) dans `intervention-service/.../InterventionDto` + entité + demande de création, `alert-service/.../InterventionRecue` (ignoré), `simulator/.../InterventionRecue` (ignoré), `frontend/core/modeles.ts`. Aucune dépendance REST entre intervention-service et incident-service : incident-service valide l'existence de l'incident en recevant l'événement ; un `incidentId` inconnu est ignoré et journalisé.

## 6. API REST (`/api/incidents`, via la gateway : route `Path=/api/incidents/**`, nouvelle variable `SERVICES_INCIDENTS_URL`)

| Méthode et chemin | Rôles | Rôle |
|---|---|---|
| `GET /api/incidents?statut=&priorite=&porteur=&actifs=` | tous rôles métier, filtrés par périmètre | Liste (500 plus récents), avec SLA restant |
| `GET /api/incidents/{id}` | idem (hors périmètre → 404) | Détail : alertes visibles, interventions, chronologie, escalades |
| `POST /api/incidents/{id}/acquittement` | ADMIN, OPERATEUR | Acquitter |
| `POST /api/incidents/{id}/resolution` | ADMIN, OPERATEUR | Résoudre (commentaire obligatoire) |
| `POST /api/incidents/{id}/commentaires` | ADMIN, OPERATEUR | Note dans la chronologie |
| `GET /api/incidents/sla` / `PUT /api/incidents/sla/{priorite}` | lecture : ADMIN, OPERATEUR, DIRECTION, resp. TPOT ; écriture : ADMIN | Délais par priorité (validation : entiers > 0, résolution > acquittement) |
| `GET /api/incidents/synthese` | idem liste | Compteurs (actifs par priorité, en retard, à acquitter) pour le bandeau |
| WebSocket `/ws/incidents` (STOMP, jeton en URL comme `/ws`) | rôles métier | `/user/queue/incidents` : changements d'incident + notifications d'escalade, **canal privé uniquement** (pas de `/topic`) |

La création d'intervention se fait par le formulaire existant (`/interventions`) pré-rempli depuis l'incident (query params `incidentId`, `porteur`, `alerteId` de l'alerte principale), comme pour les alertes.

### Périmètres (`domaine/PerimetreIncidents` + `securite/VisibiliteIncidents`)
| Rôle | Voit | Peut |
|---|---|---|
| ADMIN, OPERATEUR | tout | acquitter, résoudre, commenter ; ADMIN règle les SLA |
| RESPONSABLE_FILIALE **TPOT** | tout | lecture ; reçoit ESCALADE_1 |
| RESPONSABLE_FILIALE autre | les incidents ayant au moins une alerte dont la métrique est de sa filiale (mapping `Filiale` identique aux autres services) ; **seules ces alertes** sont listées dans le détail | lecture seule |
| DIRECTION | tout (lecture) | reçoit ESCALADE_2 |
| TECHNICIEN | uniquement les incidents liés à une de ses interventions (`technicien` = `preferred_username`) | lecture seule ; voit les motifs textuels (comme les « raisons » déjà non filtrées pour lui), pas les identifiants ni actions d'alerte |

Hors périmètre → 404 (pas 403). Les ressources `/interne/**` ne sont pas routées par la gateway.

## 7. E-mails, Mailpit, secrets

- `spring-boot-starter-mail` ; `notification/EnvoiCourriel` (interface, fake en test) ; `CourrielSmtp` avec `JavaMailSender`. Envoi asynchrone après commit, jamais dans la transaction métier.
- `infra/docker-compose.yml` : service `mailpit` (image à version fixée, conteneur `ps-mailpit`, SMTP interne `mailpit:1025`, interface web publiée uniquement sur `127.0.0.1:8025`) ; incident-service reçoit `MAIL_HOST`, `MAIL_PORT`, `MAIL_EXPEDITEUR`, et si un SMTP réel est utilisé `MAIL_UTILISATEUR` / `MAIL_MOT_DE_PASSE` (**vides pour Mailpit, jamais dans le code ni dans les logs**).
- Secrets dans `.env` (privé) et `.env.example` : `INCIDENTS_CLIENT_SECRET` (client Keycloak du service) généré par le script existant de secrets (`infra/mosquitto/generer-secrets.ps1` ne concerne que MQTT : j'ajouterai un petit script équivalent ou j'étendrai celui des secrets Keycloak, à confirmer à l'étape 4 selon ce que je trouve).
- **Résolution des destinataires** : la tâche planifiée n'a pas de jeton utilisateur. Nouveau client Keycloak confidentiel `incident-service` (client_credentials, rôle technique `DESTINATAIRES_NOTIFICATION`), et dans user-service un endpoint `GET /interne/destinataires?role=&filiale=` (comptes **activés** avec e-mail : identifiant, nom, e-mail, rôle), réservé comme `/interne/mqtt` (rôle technique + `azp` + `preferred_username` exacts, aucun utilisateur humain, même ADMIN), non routé par la gateway.
- Realm déjà importé : script idempotent `infra/keycloak/activer-incidents.sh` (leçon du commit 7b32b34 : ne pas remplacer un client avec `update -f` ; créer/mettre à jour champ par champ et **vérifier les rôles du compte de service** après coup). `generer-realm.py` mis à jour pour une nouvelle installation.
- Les comptes de démo reçoivent une adresse e-mail (`operateur@demo.tukhnanutha.tn`, `resp.tpot@…`, `direction@…`, etc.) via ce même script, sinon aucun e-mail ne part pour eux (journalisé « sans adresse »).

## 8. Reporting (BF10)

- reporting-service consomme `incidents` (nouveau listener `rapports-incidents`, earliest + offsets validés, même gestion du rejeu) → table `incident_rapport` (dernier état par numéro : priorité, filiales concernées par métrique, technicien, échéances, instants, escalade max, réouvertures).
- `domaine/CalculIncidents` (Spring-free, tests) → `IndicateursDto.incidents` : par priorité / par filiale / par technicien : nombre, **taux SLA acquittement respecté**, **taux SLA résolution respecté**, délai moyen d'acquittement et de résolution, nombre d'incidents escaladés (niveau 1, niveau 2). Un incident non encore terminé et déjà dépassé compte comme non respecté ; un incident dans les délais mais en cours est exclu du taux.
- Périmètres : ADMIN/DIRECTION/resp. TPOT : tout ; autre responsable : incidents de sa filiale (sans la ventilation par technicien) ; section absente (null) sinon, comme pour `predictions`.
- `domaine/espaces/EspaceIncidents` ajoute phrase, chiffres clés et tableau à chaque espace concerné (OPERATIONS : tout, avec ventilation technicien ; ENERGIE/ECRANS/RESEAU/METEO : leur filiale) ; `export/RapportPdf`, `RapportExcel`, `EspacePdf`, `EspaceExcel` étendus.

## 9. Frontend (`features/incidents`, Angular 18, composants autonomes)

- `core/api/incidents.service.ts` (REST + STOMP `/ws/incidents`, jeton frais, rechargement à la reconnexion, signaux), types dans `core/modeles.ts`, stub `*.testing.ts`.
- Permissions dans `core/auth/permissions.ts` : `lireIncidents` (tous les rôles métier), `gererIncidents` (ADMIN, OPERATEUR), `reglerSla` (ADMIN). Menu « Incidents » ; le responsable de filiale l'obtient dans son menu réduit ; le technicien y voit « Mes incidents ».
- Pages : **Liste** (filtres statut/priorité/Porteur, tri par urgence, colonne « SLA restant » colorée vert/orange/rouge qui décompte à la seconde), **Détail** (en-tête INC-xxxx, alertes regroupées avec alertes préventives distinguées, interventions liées, chronologie, boutons « Acquitter », « Créer une intervention », « Résoudre », bandeau « Résolution proposée »), **Paramètres SLA** (ADMIN), **notifications** : toast + compteur dans l'en-tête pour rappels et escalades reçus.
- Lien depuis le détail d'un Porteur (panneau supervision) vers son incident actif.

## 10. Tests

- **Domaine (JUnit pur)** : priorité (y compris Basse et non-baisse), fenêtre de regroupement (9 min 59 s / 10 min 01 s, glissante), cycle et transitions interdites, réouverture avant/après clôture, remplacement préventive→réelle, calcul des échéances et restants, SLA respecté/non respecté, `PolitiqueEscalade` (2/3, dépassements, idempotence par cycle), format `INC-0042`.
- **Service/Kafka** avec `HorlogeReglable` et fakes mémoire (H2, Kafka et SMTP désactivés) : rejeu et ordre inversé des événements d'alerte, deux formats de messages `alertes`, événements d'intervention (EN_INTERVENTION, proposition de résolution), clôture à 24 h, escalades avec e-mails capturés par le faux, échec d'e-mail sans blocage.
- **Sécurité** `SecuriteIncidentsTest` : 401/403/2xx par rôle ; périmètres (TPOT, filiale, technicien → 404 hors périmètre) ; `/interne/destinataires` réservé au client de service (user-service) ; `GatewayTest` : `/interne` non routé, `/api/incidents` routé.
- `WebSocketIncidentsTest` (port local, STOMP) : notification privée, pas de fuite vers un autre périmètre.
- reporting-service : `CalculIncidentsTest`, ingestion rejouée, `ExportTest` étendu (section présente/absente selon le rôle).
- frontend (Jest) : service, décompte SLA, permissions, rendu liste/détail.
- Vérification de bout en bout dans Docker **sans `down -v`** et avec la recette manuelle (§ 11, étape 8). Je n'annoncerai « réussi » que pour les commandes réellement exécutées.

## 11. Étapes et commits (un commit par étape, tests du module à chaque étape)

0. `docs/PLAN-INCIDENTS.md` (ce document) — après votre validation.
1. **Domaine** Spring-free de incident-service + module Maven + tests de règles.
2. **Persistance, ingestion Kafka (`alertes`, `interventions`), publication `incidents`**, Dockerfile, compose, route de la gateway, `.env.example`.
3. **API REST, sécurité, périmètres, WebSocket**, tests de sécurité/WS, SLA configurables.
4. **Escalade, e-mails, Mailpit**, endpoint `/interne/destinataires` dans user-service, client Keycloak + script idempotent + comptes de démo avec e-mail.
5. **Lien interventions** : `incidentId` (intervention-service, alert-service, simulateur, modeles.ts), proposition de résolution.
6. **reporting-service** : ingestion, `CalculIncidents`, espaces, PDF/Excel.
7. **Frontend** : service, pages, permissions, notifications, tests Jest.
8. **Documentation** : `cahier-des-charges.md` (BF11, matrice des rôles, plan de recette), `messages.md`, `api.md` et `RECETTE-MANUELLE.md` (test manuel détaillé du parcours complet avec les libellés réels relevés dans le frontend livré).

Ordre de recette manuelle prévu (étape 8) : panne batterie critique sur un Porteur sain → alertes regroupées en INC-xxxx (Critique, SLA 15 min/4 h) → rappel à 10 min (Mailpit + notification opérateur) → escalade 1 (resp.tpot, Mailpit) → acquittement → création d'intervention (En intervention) → technicien démarre/termine → résolution proposée → résolution → clôture (délai de 24 h ramené à une valeur courte par variable d'environnement le temps du test) → réouverture par une nouvelle panne → escalade 2 (Direction) → indicateurs SLA dans « Mes opérations » et le Tableau de bord.

## 12. Décisions (toutes validées le 4 novembre 2026)

1. **Fenêtre de regroupement** : glissante (≤ 10 min après le dernier rattachement, proposé) ou fixe (10 min après la première alerte). Dans les deux cas, une alerte plus tardive sur un incident encore actif du même Porteur… *proposé : ouvre un nouvel incident* (un Porteur peut alors cumuler plusieurs incidents actifs si les pannes sont espacées) — ou bien : *rattachement tant que l'incident est actif, sans limite de temps*. Quelle règle préférez-vous ?
2. **Correspondance sévérité → priorité** à quatre niveaux alors que BF5 n'a que trois sévérités : CRITIQUE→Critique, MAJEURE→Haute, MINEURE→Moyenne, **Basse = incident composé uniquement d'alertes préventives**. Convient-il ?
3. **Priorité qui ne baisse jamais** et **échéances recalculées à la hausse** (depuis la première alerte de règle) : d'accord ?
4. **Réouverture** : nouveau compte à rebours complet depuis la réouverture (proposé), l'ancien dépassement restant dans les statistiques.
5. **RAPPEL** : destinataires = comptes OPERATEUR uniquement, ou aussi ADMIN ?
6. **E-mails** : un e-mail par destinataire et par palier ; comptes sans adresse ignorés (journalisés). Les e-mails ne partent donc qu'une fois les adresses de démo ajoutées par le script d'étape 4. Acceptable ?
7. **Technicien** : voit les motifs textuels des alertes de ses incidents (cohérent avec les « raisons » non filtrées), mais pas la liste d'alertes ni leurs identifiants. D'accord ?
8. **Pas de pause du SLA** (nuit, maintenance du Porteur) en v1 ; un Porteur passé EN_MAINTENANCE résout ses alertes (règle existante) et l'incident est alors proposé à la résolution.
9. **Port 8089** pour incident-service et **8025** (interface Mailpit, lié à 127.0.0.1) : nouveau port publié en plus de 4200, 8080, 8180, 8090 ; acceptable pour la démo ?
10. **Mailpit** uniquement en démonstration : en production, `MAIL_*` pointe vers un vrai SMTP (TLS) — hors périmètre de ce PFE, noté dans la documentation.

Hors périmètre de BF11 : SMS, astreinte/planning de garde, pauses SLA, outbox atomique Kafka (même limite que le reste du projet), plusieurs instances d'incident-service (verrou en mémoire et diffusion STOMP en mémoire, comme alert-service).
