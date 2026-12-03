# Incidents, SLA et escalade (BF11)

Un **incident** regroupe les alertes d'un même Porteur et porte la priorité, les délais de prise en charge (SLA) et
l'escalade. Les alertes restent la source technique (BF5) ; l'incident est la vue qu'un opérateur traite.
Décisions de conception : [PLAN-INCIDENTS.md](PLAN-INCIDENTS.md). Contrats : [api](api.md) et [messages](messages.md).
Parcours de recette : [RECETTE-MANUELLE.md](RECETTE-MANUELLE.md), test 16.

## Règles

| Sujet | Règle |
| --- | --- |
| Regroupement | Toutes les alertes d'un Porteur vont dans son dernier incident **tant qu'il n'est pas résolu**, sans limite de durée. Une alerte active qui arrive sur un incident résolu (pas encore clôturé) le **rouvre**. Après la clôture, ou sans incident, une alerte ouvre un nouvel incident. |
| Numéro | `INC-0042`, dérivé de l'identifiant de l'incident. |
| Priorité | La plus haute sévérité des alertes **de règle** : Critique → **Critique**, Majeure → **Haute**, Mineure → **Moyenne**. Un incident ne contenant que des alertes préventives de l'IA est **Basse**. La priorité monte, elle ne baisse jamais. Une alerte préventive ne la change pas ; une alerte réelle du même domaine la **remplace**. |
| Cycle | Ouvert → Acquitté → En intervention → Résolu → Clôturé. Créer une intervention depuis l'incident l'acquitte et le passe « En intervention » ; si toutes les interventions sont annulées il redevient « Acquitté ». La résolution est **proposée** (jamais automatique) dès que toutes les alertes sont résolues et qu'aucune intervention n'est en cours, **quel que soit le statut, y compris Ouvert** : les escalades restantes (rappel, niveaux 1 et 2) sont alors arrêtées, la fiche affiche « Résolution proposée : toutes les alertes sont résolues » et un ADMIN ou OPERATEUR peut résoudre l'incident **sans acquittement préalable**. Un acquittement non fait après son échéance reste compté comme manqué dans les indicateurs. Si une alerte revient, la proposition disparaît et les escalades reprennent. Clôture automatique 24 h après la résolution si la panne ne revient pas (`INCIDENTS_DELAI_CLOTURE`). |
| SLA (temps réel) | Critique 15 min / 4 h, Haute 30 min / 8 h, Moyenne 2 h / 24 h, Basse 8 h / 72 h (acquittement / résolution), modifiables par l'ADMIN. Jamais en temps simulé. Un événement reçu avec plus de 10 min de retard (rejeu, démarrage) démarre son SLA à sa réception. Pas de pause en v1 (perspective). |
| Réouverture | Compte à rebours complet depuis la réouverture ; un dépassement passé reste acquis dans les statistiques. |
| Escalade | **Rappel** aux opérateurs à 2/3 du délai d'acquittement ; **niveau 1** au responsable de la filiale TPOT au dépassement du délai d'acquittement ; **niveau 2** à la Direction au dépassement du délai de résolution. Un palier n'est émis qu'une fois par cycle d'ouverture ; un rappel qui n'est pas parti alors que le délai d'acquittement est dépassé (service arrêté, passage manqué) est envoyé avec l'escalade 1, dans le même passage. |

## Droits

| Rôle | Voit | Peut |
| --- | --- | --- |
| ADMIN, OPERATEUR | tous les incidents | acquitter, résoudre (seul ou **en groupe**), commenter, créer une intervention ; l'ADMIN règle les SLA |
| Responsable de la filiale TPOT | tous | lecture ; reçoit l'escalade 1 |
| Autres responsables de filiale | les incidents ayant une alerte de leur domaine, et **seulement ces alertes** (textes d'autres domaines masqués, chronologie comprise) | lecture |
| DIRECTION | tous | lecture ; reçoit l'escalade 2 |
| TECHNICIEN | uniquement les incidents liés à ses interventions, avec les motifs mais sans identifiants d'alerte | lecture |

Un incident hors périmètre répond 404.

## Notifications

- **Interface** : WebSocket STOMP `/ws/incidents`, file privée `/user/queue/incidents` (pas de diffusion générale). Messages
  de type `INCIDENT` (changements, dans la version restreinte au périmètre de l'utilisateur), `RAPPEL`, `ESCALADE_1`,
  `ESCALADE_2` (seulement aux destinataires du palier, avec une phrase en français).
- **E-mail** : un message par destinataire et par palier. Adresses lues sur le point **interne** du service Utilisateurs
  (`GET /interne/destinataires`, jamais routé par la gateway), avec le compte de service Keycloak `incident-service`
  (rôle technique `DESTINATAIRES_NOTIFICATION`, `client_credentials`, secret `INCIDENTS_CLIENT_SECRET` dans `.env`).
  Un compte sans adresse est ignoré et journalisé. Un échec (annuaire ou SMTP) est repris toutes les 30 s, sans doublon
  pour les destinataires déjà servis, trois essais au plus (`incidents.courriel.tentatives-max`), puis le palier passe
  en `ECHEC` ; l'escalade, elle, reste visible dans la chronologie de l'incident.
- **Mailpit** (démonstration uniquement) : boîte de réception sur <http://localhost:8025> (liée à `127.0.0.1`) ; le SMTP
  (`mailpit:1025`) reste interne à Docker. Pour un vrai serveur SMTP, définir dans `.env` `MAIL_HOST`, `MAIL_PORT`,
  `MAIL_UTILISATEUR`, `MAIL_MOT_DE_PASSE` (+ `MAIL_AUTH=true`, `MAIL_STARTTLS=true`) : jamais dans le code ni les journaux.
  Un serveur SMTP de production, avec TLS, est hors périmètre du PFE.

## Installation sur une pile existante

1. Compléter `.env` sans toucher aux valeurs existantes : `./infra/mosquitto/generer-secrets.ps1` (ajoute `INCIDENTS_CLIENT_SECRET`).
2. Ajouter le client et le rôle à un realm déjà importé (idempotent, champ par champ, vérifie les rôles du compte de service ; à lancer depuis Git Bash à la racine du dépôt) :

   ```bash
   docker exec -i -e INCIDENTS_CLIENT_SECRET="$(grep '^INCIDENTS_CLIENT_SECRET=' .env | cut -d= -f2-)" -e KEYCLOAK_ADMIN_PASSWORD="$(grep '^KEYCLOAK_ADMIN_PASSWORD=' .env | cut -d= -f2-)" ps-keycloak bash < infra/keycloak/activer-incidents.sh
   ```
3. `docker compose up -d --build --no-deps incident-service mailpit gateway user-service intervention-service reporting-service frontend`
   (jamais `docker compose down -v`).

Les comptes de démonstration ont déjà une adresse `<login>@demo.tukhnanutha.tn` : les e-mails arrivent dans Mailpit.

## Données

Schéma `incidents` migré par Flyway (V1 incidents, alertes, interventions liées, chronologie, escalades, SLA ; V2 e-mails
d'escalade). Le service lit les topics `alertes` et `interventions` (groupes `incident-service-*`, `latest` au premier
démarrage : pas d'incidents fantômes ; le service Alertes rediffuse ses alertes actives à son démarrage) et publie le
topic `incidents` après chaque changement, lu par le service Rapports.

## Indicateurs (BF10)

Taux de SLA respecté (acquittement et résolution) par priorité, par filiale et par technicien, délais moyens, incidents
escaladés : section « Incidents et SLA » du tableau de bord, de l'espace de chaque filiale (le détail par technicien est
réservé à ADMIN, DIRECTION et TPOT) et des exports PDF et Excel. Un délai est « respecté » à chaque cycle, « manqué » s'il
l'a été ou si l'échéance est dépassée sans l'étape faite, « en cours » sinon (exclu du taux).

## Résolution groupée

Sur la page **Incidents**, **Résoudre les incidents dont toutes les alertes sont résolues** (ADMIN, OPERATEUR) résout d'un coup tous
les incidents dont la résolution est proposée. Le panneau affiche d'abord le **nombre d'incidents concernés**, exige un commentaire
(10 caractères au moins, le même pour tous) et une confirmation. Chaque incident est résolu séparément, avec le commentaire dans sa
chronologie ; un incident dont une alerte est revenue entre-temps est ignoré. API : `GET /api/incidents/resolvables` (nombre) et
`POST /api/incidents/resolution-groupee` (voir [api](api.md)). Les incidents résolus se clôturent seuls 24 h plus tard.

## Rejeu et réouverture

Une alerte déjà rattachée à un incident n'a jamais d'effet de réouverture (son statut ne revient pas en arrière). Une alerte
**ouverte avant la résolution** de l'incident (événement ancien rejoué, reçu en retard) est rattachée sans le rouvrir ; après la
clôture elle est ignorée au lieu d'ouvrir un nouvel incident. Seule une alerte réellement postérieure rouvre un incident résolu.
Au redémarrage le groupe Kafka reprend à son dernier offset validé. Dans la démonstration, le simulateur provoque en continu de
vraies pannes (écran, réseau, batterie) et le service IA des alertes préventives : un incident résolu mais pas encore clôturé est
donc rouvert dès qu'une nouvelle alerte arrive sur son Porteur. La colonne **Escalade** montre l'escalade du **cycle en cours**
(un incident rouvert repart sans escalade) ; l'historique complet reste disponible pour les indicateurs.
