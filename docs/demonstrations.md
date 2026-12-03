# Démonstrations : forcer une panne

Pour une démo, on peut déclencher une panne sur un Porteur précis au lieu d'attendre une panne aléatoire.

**Depuis la fiche Porteur** : dans Supervision, sélectionner un Porteur puis utiliser la section **Démo**. Choisir une
sévérité (légère, moyenne, critique) et une durée (de 100 s à 1 h), puis déclencher batterie, écran, réseau ou capteurs
météo. Plusieurs boutons peuvent être utilisés à la suite : les pannes se cumulent. « Restaurer le Porteur » efface les
pannes, la dégradation et un éventuel échec de commande en attente, puis remet la batterie simulée à 80 %.

**Action globale** : la section « Démo du simulateur · action globale » de Supervision permet de cibler tout le parc,
une ville ou un type A/B/C/D, de sélectionner plusieurs pannes et de les envoyer ensemble. Les Porteurs de type D sont
ignorés pour la panne écran. « Restaurer la cible » restaure chaque Porteur de la cible. L'état actif apparaît dans la
fiche et la liste après réception des événements Kafka « pannes ». Une demande qui enverrait plus de
`demo.max-commandes-groupe` commandes (200 par défaut) est refusée (409) avant le premier envoi : ciblez une ville ou un type.
Les durées proposées (100 secondes, 5 minutes…) sont calculées avec la période d'envoi configurée du simulateur.
Les pannes simulées affichées sont réservées aux rôles de supervision ; un responsable de filiale ne les voit pas.

| Panne | Effet dans le simulateur | Ce qu'on voit |
| --- | --- | --- |
| `BATTERIE` | La sévérité fixe l'effet : charge limitée à 70/40/15 %, stockage réduit et consommation accrue. La demande expire à la durée choisie. `REDEMARRER_COEUR` échoue pendant une panne critique. | Batterie et autonomie diminuent ; une batterie critique peut déclencher les règles existantes. |
| `ECRAN` | Écran éteint (types A, B, C), durée choisie | Alerte « Écran éteint » si la règle est active |
| `RESEAU` | Légère : débit réduit ; moyenne : débit très réduit ; critique : aucun message publié | Mesures débit faibles, ou HORS_LIGNE et alerte après le délai configuré |
| `CAPTEURS_METEO` | Valeurs météo sentinelles simulées (température −99 °C, humidité et vent à 0) | Valeurs anormales consultables dans la fiche et l'historique des mesures |
| `DEGRADATION_BATTERIE` | Stockage de moins en moins efficace et consommation accrue, selon la sévérité | Baisse progressive de charge et recommandations BF8 possibles |
| `AUCUNE` | Restauration complète des pannes simulées | Batterie simulée à 80 %, mesures normales au prochain envoi |
| `ECHEC_COMMANDE` | La prochaine commande à distance reçue par ce Porteur échoue (« Échec forcé (démonstration) ») | Commande ECHOUEE, bouton « Créer une intervention » |

**Par l'API** (service Télémétrie, via la gateway ; jeton d'un compte ADMIN ou OPERATEUR) :

```bash
curl -X POST http://localhost:8080/api/demo/pannes -H "Authorization: Bearer $JETON" \
     -H "Content-Type: application/json" -d '{"porteurCode": "TN-SOU-001", "panne": "BATTERIE", "severite": "CRITIQUE", "dureeTicks": 20}'
```

Pour cibler tout le parc, une ville ou un type et combiner les pannes, appeler `POST /api/demo/pannes/groupe` :

```json
{"portee":"VILLE","ville":"Sousse","pannes":["BATTERIE","CAPTEURS_METEO"],"severite":"MOYENNE","dureeTicks":60}
```

Les valeurs de `portee` sont `PARC`, `VILLE` et `TYPE` ; la portée `TYPE` attend aussi `type` (`A`, `B`, `C` ou `D`).
Pour restaurer une cible, envoyer `"pannes":["AUCUNE"]`. La réponse donne les Porteurs ciblés, le nombre de
commandes MQTT envoyées et les Porteurs ignorés parce qu'ils n'ont pas d'écran. Chaque demande est validée contre les
Porteurs actuellement supervisés ; seuls ADMIN et OPERATEUR peuvent appeler ces routes.

Réponse 202 (commande transmise) ; 404 si le Porteur n'est pas simulé (planifié jamais connecté, retiré, inconnu),
409 pour une panne d'écran sur un type D à l'appel individuel, 400 si la saisie est invalide (`dureeTicks` entre 1 et 720, 20 par défaut),
503 si le broker MQTT est injoignable ; 401 sans jeton, 403 pour un rôle autre qu'ADMIN ou OPERATEUR.
L'API est active par défaut ; `DEMO_ENABLED=false` la désactive (à faire en production).

**Directement en MQTT** : le simulateur écoute le topic `simulateur/pannes` (client MQTT dédié, réabonnement automatique) :

```bash
mosquitto_pub -h localhost -u telemetry-service -P "$MQTT_TELEMETRIE_MOT_DE_PASSE" -t simulateur/pannes \
  -m '{"porteurCode":"TN-SOU-001","panne":"ECRAN","dureeTicks":20,"severite":"CRITIQUE"}'
```

Pour une démo sans pannes aléatoires parasites, désactiver les pannes aléatoires du simulateur (seules les pannes injectées à la main apparaissent) :

```bash
SIMULATEUR_PANNES_ALEATOIRES=false docker compose up -d simulator
```

La probabilité par défaut (`SIMULATEUR_PROBABILITE_PANNE`, 0.0005 par Porteur et par envoi) donne au plus une panne aléatoire par Porteur et par journée simulée. Une panne BATTERIE injectée garde la charge au niveau imposé pendant toute sa durée (pas de recharge solaire) ; elle ne se résout qu'après la durée choisie ou une intervention.

La commande MQTT directe nécessite le client Mosquitto local, le port 1883 exposé
en mode développement et le secret chargé depuis l'environnement, sans l'afficher.
En Docker, privilégier l'API authentifiée ou l'interface. L'accès anonyme est refusé ;
voir [Sécurité MQTT](mqtt.md).
