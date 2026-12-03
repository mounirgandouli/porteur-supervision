# Messages MQTT et Kafka

## Message MQTT

Topic : `porteurs/{code}/telemetry` — exemple :

```json
{
  "porteurCode": "TN-SOU-001", "type": "A", "ville": "Sousse",
  "latitude": 35.83, "longitude": 10.64, "horodatage": "2026-10-29T12:00:00Z",
  "heureSimulee": "14:30",
  "batteriePct": 78.4, "productionSolaireW": 1210.5, "productionEolienneW": 32.0,
  "consommationW": 214.8, "utilisateursWifi": 37, "debitMbps": 55.6, "ecranActif": true,
  "temperatureC": 25.9, "humiditePct": 46.2, "ventKmh": 25.4,
  "modeEconomie": false, "contenuEcran": "campagne-standard"
}
```

Le service Télémétrie **rejette** (et journalise, au plus une fois par minute et par code) un message dont le code n'est pas
enregistré dans le parc ou dont le Porteur est RETIRE. Le type et la position affichés viennent du registre du parc.

## Événements Kafka (topic `parc`)

Clé : code du Porteur. Chaque événement porte la **fiche complète** après l'opération, si bien qu'un consommateur peut
reconstruire le registre en relisant le topic (c'est ce que fait le service Télémétrie à chaque démarrage).

```json
{
  "type": "DEPLACEMENT", "porteurCode": "TN-SOU-004", "horodatage": "2026-10-29T14:02:11Z",
  "source": "parc-service", "motif": "Travaux de voirie",
  "porteur": { "code": "TN-SOU-004", "type": "C", "ville": "Monastir", "latitude": 35.76, "longitude": 10.81,
               "statut": "EN_SERVICE", "dateMiseEnServicePrevue": "2026-11-15", "miseEnServiceAt": "2026-10-29T13:40:05Z" }
}
```

| Type | Émis par | Effet |
| --- | --- | --- |
| `AJOUT`, `MODIFICATION`, `DEPLACEMENT`, `MAINTENANCE_DEBUT`, `MAINTENANCE_FIN`, `RETRAIT` | parc-service | Fiche mise à jour dans le registre de la Télémétrie |
| `SUPPRESSION` | parc-service | Le Porteur (et ses éventuelles mesures) est effacé ; pas de fiche |
| `PREMIERE_CONNEXION` | telemetry-service | Premier message d'un Porteur PLANIFIE ; pas de fiche |
| `MISE_EN_SERVICE` | parc-service | Confirme PLANIFIE → EN_SERVICE après une `PREMIERE_CONNEXION` |

Le service Alertes lit aussi ce topic (relu en entier à chaque démarrage) pour connaître les Porteurs en maintenance ou retirés ;
le service Rapports pour la ville, le type et les périodes de maintenance (voir [Rapports](rapports.md)).

## Autres topics Kafka

| Topic | Producteur | Consommateur | Contenu (clé = code du Porteur) |
| --- | --- | --- | --- |
| `mesures` | telemetry-service | alert-service, reporting-service | Chaque mesure acceptée : `porteurCode`, `type`, `ville`, `latitude`, `longitude` (selon le registre du parc), `horodatage`, `recueA`, `heureSimulee`, `batteriePct`, `productionSolaireW`, `productionEolienneW`, `consommationW`, `utilisateursWifi`, `debitMbps`, `ecranActif`, `temperatureC`, `humiditePct`, `ventKmh`, `modeEconomie`, `contenuEcran`, `statutParc` (statut administratif du registre ; position, réglages et statut absents des messages plus anciens) |
| `statuts` | telemetry-service | alert-service, reporting-service | Chaque changement de statut technique : `porteurCode`, `ancienStatut`, `nouveauStatut` (EN_SERVICE / DEGRADE / HORS_LIGNE), `raisons`, `horodatage` |
| `alertes` | alert-service | telemetry-service (statut DEGRADE), reporting-service, ia-service (historique des alertes) | Chaque création et chaque changement d'alerte : `{"type": "NOUVELLE" \| "MISE_A_JOUR", "alerte": {...}}` |
| `commandes` | commande-service | reporting-service ; futurs services (audit, IA) | Chaque changement de statut d'une commande à distance : la commande complète (`id`, `porteurCode`, `type`, `parametres`, `statut`, `auteur`, dates, `message`) |
| `interventions` | intervention-service | alert-service (résolution de l'alerte liée), simulateur (réparation corrective), reporting-service | Chaque création et chaque changement : intervention complète, dont `nature` (`CORRECTIVE` par défaut ou `PREVENTIVE`), `domainesControle` (ENERGIE/RESEAU/ECRAN/METEO) et `resultatsControle` (CONFORME/A_SURVEILLER/REPARATION_NECESSAIRE). Le simulateur ne répare que les interventions correctives terminées. |

### Pannes de démonstration (MQTT `simulateur/pannes`, Kafka `pannes`)

Contrat dupliqué : `telemetry-service/.../demo/{CommandePanne,PanneSimulee,SeveritePanne}` ↔ `simulator/.../mqtt/{CommandePanne,PanneForcee,SeveritePanne}`.

- **Commande** (MQTT, telemetry-service → simulateur, compte de service) :
  `{"porteurCode": "TN-SOU-001", "panne": "CAPTEURS_METEO", "dureeTicks": 60, "severite": "MOYENNE"}`.
  `panne` : `BATTERIE`, `ECRAN`, `RESEAU`, `CAPTEURS_METEO` (mesures météo anormales, visibles dans la température),
  `DEGRADATION_BATTERIE`, `ECHEC_COMMANDE` (la prochaine commande à distance échoue) ou `AUCUNE` (restauration complète).
  `dureeTicks` : 1 à 720 envois du simulateur (20 par défaut) ; `severite` : `LEGERE`, `MOYENNE`, `CRITIQUE` (défaut).
  Les pannes se cumulent ; `AUCUNE` ne se combine avec aucune autre.
- **Événement** (Kafka `pannes`, simulateur → ia-service et telemetry-service) :
  `{"porteurCode", "panne", "etat": "DEBUT" | "FIN", "horodatage", "heureSimulee", "batteriePct"}`.
  `panne` y vaut `BATTERIE`, `ECRAN`, `RESEAU`, `CAPTEURS_METEO`, `DEGRADATION_BATTERIE` ou `BATTERIE_FAIBLE` (charge sous 20 %).
  Deux consommateurs, deux groupes : ia-service (étiquettes d'entraînement ; `CAPTEURS_METEO` est une étiquette d'anomalie
  routée vers la métrique `TEMPERATURE_C`) et `telemetry-service-pannes-simulees` (`AbonnePannesSimulees`, affichage de
  démonstration, désactivé avec `demo.enabled=false`).
- **Télémétrie** : chaque mesure du simulateur porte `pannesSimulees` (ensemble des pannes injectées en cours).
  telemetry-service le stocke et l'expose dans `PorteurDto.pannesSimulees`, **uniquement** si `demo.enabled=true` et pour
  les rôles à périmètre complet (ADMIN, OPERATEUR, TECHNICIEN, DIRECTION) : vide pour un responsable de filiale.
- **Écritures concurrentes** : la mesure MQTT et l'événement Kafka modifient le même `Porteur` ; une version optimiste
  (`@Version`) empêche qu'une écriture écrase l'autre, la seconde est rejouée sur l'état à jour (`ReessaiOptimiste`).

### Topic `predictions` (BF8)

Producteur : ia-service. Consommateurs : alert-service pour les alertes préventives et reporting-service pour les
indicateurs et synthèses des espaces filiales. La clé Kafka est le code du Porteur. Le message contient la prédiction
expliquée (`autonomieH`, `risque`, anomalie, métriques et explications), les informations du Porteur et du modèle, ainsi
que les dates `horodatage`/`mesureLe`, `calculeeLe`, `expireLe`, `validiteSecondes`, `ancienneteSecondes` et
`fraicheur` (`ACTUELLE` ou `PERIMEE`). `mesureLe` reprend l'horodatage de la mesure source. La validité se calcule en
temps réel, indépendamment de l'accélération simulée. ia-service ne publie que les prédictions encore actuelles ; les
consommateurs vérifient aussi l'âge et l'expiration avant d'ouvrir ou de calculer une alerte préventive.

Le topic `parc` est **compacté** (`cleanup.policy=compact`, clé = code du Porteur) : le dernier événement de chaque Porteur, avec sa fiche complète, n'expire jamais. parc-service republie la fiche de chaque Porteur (type `MODIFICATION`, horodatage = dernière modification) à chaque démarrage ; les consommateurs la rejouent sans effet. Un topic existant passe en compactage au redémarrage de parc-service (`spring.kafka.admin.modify-topic-configs`), sans perte de message.

Pour les observer : **Kafka UI** sur http://localhost:8090 (cluster `porteurs` → Topics → `parc` → Messages).

Les événements partent après le commit en base. Si Kafka est injoignable, l'opération reste enregistrée et l'échec est journalisé
(pas encore d'outbox transactionnelle).

### Topic `incidents` (BF11)

Publié par le service Incidents après chaque création ou changement d'incident (après validation de la transaction), clé =
numéro (`INC-0042`), lu par le service Rapports (groupe `rapports-incidents`). Instantané complet ; le champ `heureServeur`
donne l'instant de calcul (un instantané plus ancien que celui déjà gardé est ignoré).

```json
{
  "id": 42, "numero": "INC-0042", "porteurCode": "TN-SOU-001",
  "statut": "OUVERT", "priorite": "CRITIQUE",
  "creeLe": "2026-11-04T10:00:00Z", "debutSla": "2026-11-04T10:00:00Z",
  "echeanceAcquittement": "2026-11-04T10:15:00Z", "echeanceResolution": "2026-11-04T14:00:00Z",
  "acquitteLe": null, "acquittePar": null, "resoluLe": null, "resoluPar": null, "commentaireResolution": null,
  "clotureLe": null, "reouvertures": 0, "resolutionProposee": false,
  "acquittementManque": false, "resolutionManquee": false,
  "slaAcquittementRespecte": null, "slaResolutionRespecte": null,
  "restantAcquittementS": 900, "restantResolutionS": 14400,
  "escaladeMax": null, "metriques": ["BATTERIE_PCT"], "techniciens": [],
  "alertes": [{"alerteId": 41, "regleNom": "Batterie < 10 %", "metrique": "BATTERIE_PCT", "severite": "CRITIQUE",
               "type": "REGLE", "statut": "OUVERTE", "message": "Batterie à 8 %", "ouverteLe": "2026-11-04T10:00:00Z",
               "resolueLe": null, "remplaceeParAlerteId": null}],
  "interventions": [{"interventionId": 7, "technicien": "technicien", "statut": "PLANIFIEE"}],
  "evenements": [{"instant": "2026-11-04T10:00:00Z", "type": "OUVERTURE", "auteur": "système", "detail": "Incident ouvert sur TN-SOU-001 …"}],
  "heureServeur": "2026-11-04T10:00:00Z"
}
```

`statut` : `OUVERT`, `ACQUITTE`, `EN_INTERVENTION`, `RESOLU`, `CLOTURE`. `priorite` : `CRITIQUE`, `HAUTE`, `MOYENNE`, `BASSE`.
`escaladeMax` : `null`, `ESCALADE_1` ou `ESCALADE_2` (le rappel n'est pas une escalade). `acquittementManque` /
`resolutionManquee` : l'étape a eu lieu après son échéance, à un cycle quelconque (un incident rouvert garde son
dépassement passé). Le service Incidents **lit** les topics `alertes` (enveloppe `{type, alerte}` et anciens messages
bruts) et `interventions`.

### Topic `interventions` : champ `incidentId` (BF11)

`InterventionDto` porte `incidentId` (nullable) : l'incident d'origine. Le service Incidents l'utilise pour passer
l'incident « En intervention » à la création, suivre l'état de l'intervention (planifiée, en cours, terminée, annulée) et
proposer la résolution. Sous-ensembles lus : `alert-service` (`InterventionRecue`), simulateur (`InterventionRecue`),
service Incidents (`InterventionRecue` : `id`, `porteurCode`, `incidentId`, `technicien`, `statut`, `createur`).

### WebSocket `/ws/incidents` (STOMP, BF11)

Connexion `ws(s)://<hôte>/ws/incidents?access_token=<jeton>` (jeton accepté dans l'URL pour `/ws` seulement), abonnement
à `/user/queue/incidents` (file privée, aucun `/topic`). Message :

```json
{"type": "INCIDENT | RAPPEL | ESCALADE_1 | ESCALADE_2", "incident": { … IncidentDto restreint au périmètre … },
 "message": "Rappel : l'incident INC-0042 (Critique) sur TN-SOU-001 n'est pas encore acquitté."}
```

`INCIDENT` : création ou changement (`message` nul). `RAPPEL` : opérateurs ; `ESCALADE_1` : responsables de la filiale
TPOT ; `ESCALADE_2` : Direction.

### Topic `campagnes` (BF12)

Publié par le service Campagnes (clé = code du Porteur, pour garder l'ordre début → fin), lu par le service Incidents
(groupe `incident-service-campagnes`). Un événement par début et par fin d'**extinction d'écran** pendant une campagne en cours.

```json
{
  "type": "INTERRUPTION_DEBUT", "interruptionId": 12, "porteurCode": "TN-SOU-002",
  "campagneId": 3, "campagneTitre": "Soldes d'hiver", "annonceur": "Café Médina",
  "cause": "PANNE", "debut": "2026-11-04T10:00:00Z", "fin": null
}
```

`type` : `INTERRUPTION_DEBUT`, `INTERRUPTION_FIN` (alors `fin` est renseigné). Seules les causes `ECRAN_ETEINT` et `PANNE`
intéressent les incidents (les autres interruptions restent dans le rapport). Le service Campagnes **lit** `parc`, `mesures`
(`heureSimulee`, `utilisateursWifi`, `ecranActif`, `contenuEcran`), `statuts` et `alertes`, et envoie ses changements de
contenu par REST à commande-service (`CHANGER_CONTENU_ECRAN`).
