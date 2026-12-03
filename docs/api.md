# API REST

## API REST du service Parc (port 8083)

| Méthode | URL | Effet |
| --- | --- | --- |
| GET | `/api/parc/porteurs?inclureRetires=false` | Registre des Porteurs |
| GET | `/api/parc/porteurs/{code}` | Une fiche |
| POST | `/api/parc/porteurs` | Ajout (`code`, `type`, `ville`, `latitude`, `longitude`, `dateMiseEnServicePrevue`) → 201, statut PLANIFIE |
| PUT | `/api/parc/porteurs/{code}` | Modification (`type`, `dateMiseEnServicePrevue`, et pour un PLANIFIE seulement `ville` + `latitude` + `longitude`, sans historique) |
| GET | `/api/parc/porteurs/{code}/deplacements` | Historique des déplacements, du plus récent au plus ancien |
| POST | `/api/parc/porteurs/{code}/deplacements` | Déplacement (`ville`, `latitude`, `longitude`, `motif`) → 201 |
| POST | `/api/parc/porteurs/{code}/maintenance` | Mise en maintenance (`motif`) — seulement depuis EN_SERVICE |
| DELETE | `/api/parc/porteurs/{code}/maintenance` | Fin de maintenance |
| POST | `/api/parc/porteurs/{code}/retrait` | Retrait / archivage (`motif`) |
| DELETE | `/api/parc/porteurs/{code}` | Suppression définitive (PLANIFIE jamais connecté) → 204 |

Erreurs au format ProblemDetail (`{"status": 409, "detail": "Le code TN-SOU-004 est déjà utilisé"}`) :
400 saisie invalide, 404 Porteur inconnu, 409 opération refusée par les règles du parc.

## API REST du service Alertes (port 8082)

| Méthode | URL | Effet |
| --- | --- | --- |
| GET | `/api/alertes?statut=OUVERTE&statut=ACQUITTEE&limite=200` | Alertes (filtre facultatif, plusieurs statuts possibles), des plus récentes aux plus anciennes |
| GET | `/api/alertes/{id}` | Une alerte |
| POST | `/api/alertes/{id}/acquitter` | OUVERTE → ACQUITTEE |
| POST | `/api/alertes/{id}/resoudre` | OUVERTE ou ACQUITTEE → RESOLUE (manuelle) |
| POST | `/api/alertes/{id}/cloturer` | RESOLUE → CLOTUREE |
| GET | `/api/regles` | Règles |
| GET | `/api/regles/{id}` | Une règle |
| POST | `/api/regles` | Création (`nom`, `metrique`, `operateur`, `seuil`, `severite`, `active`) → 201 |
| PUT | `/api/regles/{id}` | Modification (mêmes champs) ; désactiver résout les alertes actives de la règle |
| DELETE | `/api/regles/{id}` | Suppression → 204 ; les alertes passées gardent le nom de la règle |
| WebSocket | `/ws` (STOMP) | S'abonner à `/topic/alertes` |

Erreurs au format ProblemDetail : 400 saisie invalide, 404 inconnu, 409 transition interdite (ex. acquitter une alerte résolue).

## API REST du service Télémétrie (port 8081)

| Méthode | URL | Réponse |
| --- | --- | --- |
| GET | `/api/porteurs` | Porteurs supervisés (enregistrés, non retirés, ayant déjà émis) avec leur état courant |
| GET | `/api/porteurs/{code}` | Un Porteur (404 s'il n'a encore envoyé aucune mesure) |
| GET | `/api/porteurs/{code}/mesures?limite=60` | Dernières mesures, de la plus ancienne à la plus récente |
| GET | `/api/statistiques` | Indicateurs du parc |
| POST | `/api/demo/pannes` | Démonstration sur un Porteur (`porteurCode`, `panne`, `dureeTicks`, `severite`) → 202 |
| POST | `/api/demo/pannes/groupe` | Démonstration sur `PARC`, `VILLE` ou `TYPE` (`pannes[]`, `dureeTicks`, `severite`) → 202 ; 409 au-delà de `demo.max-commandes-groupe` commandes (200 par défaut), avant tout envoi |
| GET | `/api/demo/configuration` | `periodeEnvoiSecondes`, `dureeParDefautEnvois`, `dureeMaxEnvois`, `maxCommandesGroupe` (ADMIN, OPERATEUR) ; les durées affichées en dépendent. 503 « Simulateur injoignable » (message fixe) si le broker MQTT refuse la commande |
| GET | `/actuator/health` | Santé du service (même chose sur le service Parc) |

## Accès MQTT interne (hors gateway)

`POST /api/parc/mqtt/resynchronisation` (ADMIN, `?forcer=true`) réapplique les ACL sur le broker en marche (voir [MQTT](mqtt.md)). `GET /api/demo/configuration` (ADMIN, OPERATEUR) donne la période d'envoi du simulateur et le plafond des demandes groupées.

GET /interne/mqtt/porteurs/{code} sur parc-service retourne utilisateur et motDePasse, avec Cache-Control: no-store. Réservé au compte de service Keycloak simulateur (rôle IDENTIFIANTS_MQTT et identité vérifiée), refusé aux utilisateurs, même ADMIN. Absent des routes gateway. Le POST public de création du Porteur retourne motDePasseMqtt une seule fois. Voir [Sécurité MQTT](mqtt.md).

## API REST du service Incidents (port 8089, BF11)

Via la gateway : `/api/incidents/**`. Jeton Bearer obligatoire ; les réponses sont limitées au périmètre de
l'utilisateur (hors périmètre : **404**, pas 403). Erreurs au format `ProblemDetail` (`detail` en français) : 400 saisie
invalide, 403 rôle insuffisant, 404 inconnu ou hors périmètre, 409 action impossible dans l'état actuel.

| Méthode et chemin | Rôles | Rôle |
| --- | --- | --- |
| `GET /api/incidents?statut=&priorite=&porteur=&actifs=` | tous les rôles métier | Les 500 incidents les plus récents du périmètre, avec compteurs SLA calculés par le serveur (`restantAcquittementS`, `restantResolutionS`, négatif = dépassé, `null` = étape faite) |
| `GET /api/incidents/{id}` | tous les rôles métier | Détail : alertes visibles, interventions liées, chronologie |
| `GET /api/incidents/synthese` | tous les rôles métier | Compteurs : `actifs`, `aAcquitter`, `enRetard`, `resolutionsProposees`, `actifsParPriorite` |
| `POST /api/incidents/{id}/acquittement` | ADMIN, OPERATEUR | Acquitter (depuis `OUVERT`, sinon 409) |
| `POST /api/incidents/{id}/resolution` | ADMIN, OPERATEUR | Résoudre ; corps `{"commentaire": "…"}` (10 à 2000 caractères) ; depuis `ACQUITTE` ou `EN_INTERVENTION` |
| `GET /api/incidents/resolvables` | ADMIN, OPERATEUR | Nombre d'incidents que la résolution groupée résoudrait : `{"nombre": 29}` |
| `POST /api/incidents/resolution-groupee` | ADMIN, OPERATEUR | Résout les incidents dont la résolution est proposée ; corps `{"commentaire": "…"}` (10 à 2000 caractères) → `{"resolus": 29}` |
| `POST /api/incidents/{id}/commentaires` | ADMIN, OPERATEUR | Note dans la chronologie ; corps `{"texte": "…"}` (500 caractères au plus) |
| `GET /api/incidents/sla` | ADMIN, OPERATEUR, RESPONSABLE_FILIALE, DIRECTION | Délais par priorité : `[{"priorite": "CRITIQUE", "acquittementMinutes": 15, "resolutionMinutes": 240}, …]` |
| `PUT /api/incidents/sla/{priorite}` | ADMIN | Modifier les délais ; corps `{"acquittementMinutes": 10, "resolutionMinutes": 120}` (entiers ≥ 1, résolution > acquittement) ; s'applique aux échéances calculées ensuite |

La création d'une intervention depuis un incident passe par `POST /api/interventions` avec le champ facultatif
`incidentId` (le formulaire s'ouvre pré-rempli avec `?porteur=…&incident=…&alerte=…`).

Temps réel : WebSocket `/ws/incidents` (voir [messages](messages.md)).

### Accès interne aux destinataires (hors gateway)

`GET /interne/destinataires?role=OPERATEUR|RESPONSABLE_FILIALE|DIRECTION…&filiale=TPOT` sur le service Utilisateurs
(port 8084) : comptes actifs du rôle, avec adresse e-mail (`identifiant`, `nom`, `email`, `role`, `filiale`). Réservé au
jeton du compte de service du service Incidents (rôle `DESTINATAIRES_NOTIFICATION` + `azp=incident-service` +
`preferred_username=service-account-incident-service`) : aucun utilisateur, même ADMIN. Aucune route de la gateway ne le publie.

### Rapports (BF10) : `incidents`

`GET /api/rapports/indicateurs` renvoie en plus `incidents` : `global`, `parPriorite`, `parFiliale`, `parTechnicien`
(`null` hors ADMIN, DIRECTION et TPOT) et `synthese`. Chaque ligne : `cle`, `total`, `acquittementsRespectes`,
`acquittementsManques`, `tauxAcquittement`, `resolutionsRespectees`, `resolutionsManquees`, `tauxResolution`,
`delaiMoyenAcquittementMin`, `delaiMoyenResolutionMin`, `escalades1`, `escalades2`. La section `INCIDENTS` figure dans
`sections` pour ADMIN, DIRECTION, TPOT et les filiales qui ont des alertes (pas TDC) ; elle est absente des exports sinon.

## API REST du service Campagnes (port interne 8091, BF12)

Via la gateway : `/api/annonceurs/**` et `/api/campagnes/**`. Jeton Bearer obligatoire. Lecture : ADMIN, TPUB, OPERATEUR,
DIRECTION ; écriture : ADMIN et responsable TPUB ; tout autre rôle : 403. Détail : [campagnes](campagnes.md).

| Méthode | URL | Effet |
| --- | --- | --- |
| GET, POST | `/api/annonceurs` | Liste ; création (nom, contact, e-mail, téléphone, secteur) |
| GET, PUT | `/api/annonceurs/{id}` | Lecture ; modification (y compris activation) |
| GET | `/api/campagnes?statut=&annonceur=&ville=` | Liste avec avancement et taux de diffusion |
| POST | `/api/campagnes` | Création d'un brouillon (annonceur, titre, dates, créneaux, ciblage) → 201 |
| GET, PUT, DELETE | `/api/campagnes/{id}` | Lecture ; modification d'un brouillon ; suppression d'un brouillon |
| POST, GET | `/api/campagnes/{id}/visuel` | Téléversement (multipart, PNG/JPEG) ; lecture de l'image |
| GET | `/api/campagnes/ecrans?villes=&types=` | Écrans correspondant à un ciblage (aide du formulaire) |
| POST | `/api/campagnes/{id}/verification` | Aperçu : écrans résolus et conflits |
| POST | `/api/campagnes/{id}/validation`, `/suspension`, `/reprise`, `/brouillon` | Transitions ; 409 avec la liste des `conflits` si un écran est déjà pris |
| PATCH | `/api/campagnes/{id}/fin` | Prolongation (`{"dateFin": "2026-12-31"}`) |
| GET | `/api/campagnes/{id}/resultats` | Heures prévues et diffusées, taux, audience, par ville et par écran, interruptions |
| GET | `/api/campagnes/{id}/rapport?format=pdf` | Rapport annonceur (PDF, généré à la demande) |

Erreurs : 400 (données ou fichier invalides), 403, 404, 409 (statut ou conflit).

## Documentation OpenAPI (BNF5)

Chaque service REST génère sa description OpenAPI 3 (springdoc, JSON seulement, pas d'interface Swagger) et la gateway l'expose sous
`/api/docs/<service>`. **Réservé au rôle ADMIN** : la gateway exige un jeton valide, le service vérifie le rôle (autres rôles : 403, sans jeton : 401).
L'URL interne `/v3/api-docs` d'un service n'est pas publiée par la gateway.

| Service | URL via la gateway (http://localhost:8080) | Source |
| --- | --- | --- |
| Parc | `/api/docs/parc` | parc-service `/v3/api-docs` |
| Télémétrie | `/api/docs/telemetrie` | telemetry-service `/v3/api-docs` |
| Alertes et règles | `/api/docs/alertes` | alert-service `/v3/api-docs` |
| Utilisateurs | `/api/docs/utilisateurs` | user-service `/v3/api-docs` |
| Commandes | `/api/docs/commandes` | commande-service `/v3/api-docs` |
| Interventions | `/api/docs/interventions` | intervention-service `/v3/api-docs` |
| Rapports | `/api/docs/rapports` | reporting-service `/v3/api-docs` |
| Incidents | `/api/docs/incidents` | incident-service `/v3/api-docs` |
| Campagnes | `/api/docs/campagnes` | campagne-service `/v3/api-docs` |
| IA (FastAPI) | `/api/docs/ia` | ia-service `/api/ia/openapi.json` (les pages `/docs` et `/redoc` de FastAPI restent désactivées) |

Exemple (jeton d'un compte `admin`, flux PKCE ou `docs/securite.md`) :

```bash
curl -s -H "Authorization: Bearer $JETON" http://localhost:8080/api/docs/campagnes | python -m json.tool | head
```

Le JSON se visualise dans n'importe quel lecteur OpenAPI (Swagger Editor, Postman : *Import*). La gateway elle-même n'a pas d'API propre.
Les services sont couverts par `OpenApiAdminSeulementTest` (401 / 403 / 200) et la gateway par `GatewayTest`.
