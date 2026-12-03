# Tests

```bash
cd backend && mvn test                              # les 8 services d'un coup (pom parent multi-modules)
cd simulator && mvn test           # physique du Porteur virtuel, synchronisation avec le registre du parc
cd backend && mvn -pl parc-service test             # règles du cycle de vie + API REST sur base H2, événements publiés
cd backend && mvn -pl telemetry-service test        # statut déduit des alertes, registre du parc, rejet de la télémétrie, diffusion, API REST sur H2
cd backend && mvn -pl alert-service test            # moteur de règles, cycle de vie, API alertes et règles sur H2, WebSocket STOMP réel
cd backend && mvn -pl gateway test                  # jeton exigé, routage vers chaque service, jeton dans l'URL pour /ws seulement
cd backend && mvn -pl user-service test             # règles des comptes, appels exacts à l'API Keycloak, API ADMIN seulement
cd backend && mvn -pl commande-service test         # cycle de vie, expiration, accusés dans le désordre, refus, droits, WebSocket STOMP réel
cd backend && mvn -pl intervention-service test     # cycle de vie, rapport obligatoire, refus (RETIRE, liens), annulation au retrait, droits et périmètres
cd backend && mvn -pl reporting-service test        # calcul des KPI, ingestion des topics (rejeu), droits par filiale, PDF et Excel relus
```

Chaque service a une classe `Securite*Test` : accès refusé sans jeton (401), refusé ou autorisé selon le rôle (403 / 2xx),
filtrage des alertes par filiale ; le test WebSocket utilise de vrais jetons signés.

Frontend : `cd frontend && npm test` (Jest, sans navigateur) — droits par rôle, menus et boutons masqués, liste des
règles d'alerte, page Utilisateurs, section Commandes (actions selon type et état, confirmation, suivi), pages Interventions et Mes interventions, regroupement des notifications, statut affiché en maintenance.

Les tests n'ont besoin ni de Kafka ni de MQTT (`*.kafka.enabled=false`, `mqtt.enabled=false`) : les publications Kafka
sont capturées par des doublures en mémoire.

## Broker MQTT authentifié

La suite optionnelle SecuriteBrokerMqttTest exige le broker isolé de infra/mosquitto/compose.test.yml et MQTT_TEST_BROKER. La procédure et les résultats sont décrits dans [Sécurité MQTT](mqtt.md). Les autres tests restent sans broker externe.


## Dernière exécution complète (4 novembre 2026)

Machine : Windows 11, 12 processeurs, 8 Go de mémoire alloués à Docker, tout sur un seul hôte. Les tests backend tournent
dans `maven:3.9-eclipse-temurin-21` (pas de Maven local).

| Module | Passés | Échecs | Ignorés | Remarque |
| --- | ---: | ---: | ---: | --- |
| gateway | 8 | 0 | 0 | |
| parc-service | 56 | 0 | 5 | ignorés : suites qui exigent un broker réel (`MQTT_TEST_BROKER`) |
| telemetry-service | 74 | 0 | 0 | |
| alert-service | 68 | 0 | 0 | |
| user-service | 23 | 0 | 0 | |
| commande-service | 29 | 0 | 0 | |
| intervention-service | 61 | 0 | 3 | ignorés : tests PostgreSQL (`POSTGRES_TEST_URL`) |
| reporting-service | 54 | 0 | 0 | |
| simulateur | 55 | 0 | 0 | |
| frontend (Jest) | 106 | 0 | 0 | `npm run build` réussi |
| ia-service (pytest) | 52 | 0 | 0 | |
| infra (scan des secrets, JSON, scripts) | 28 + 8 | 0 | 0 | `infra/test_secrets_depot.py`, `infra/mosquitto/test_initialiser.py` |

Les tests ignorés ne comptent pas comme réussis : ils ont été exécutés à part, voir plus bas.

## Couverture de code (5 novembre 2026)

Mesurée par JaCoCo (Java), Jest + `jest-preset-angular` (frontend) et `pytest-cov` (ia-service) lors d'une exécution complète **avec** PostgreSQL et
Mosquitto réels (les tests `Flyway` et `MQTT` ne sont donc pas ignorés ; seul 1 test de parc-service reste ignoré). Le seuil visé est
**70 % de lignes par module** (BNF5). Il est **affiché, pas bloquant** : le build n'échoue pas en dessous. Rapports : voir
[Intégration continue et qualité](integration-continue.md) ; commande : `python infra/ci/resume_couverture.py backend`.

| Module | Tests | Lignes | Instructions | Branches | Seuil 70 % (lignes) |
| --- | ---: | ---: | ---: | ---: | --- |
| gateway | 11 | 90,6 % | 91,2 % | 33,3 % | atteint |
| parc-service | 59 (1 ignoré) | 86,1 % | 86,2 % | 72,5 % | atteint |
| telemetry-service | 76 | 76,0 % | 80,0 % | 69,5 % | atteint |
| alert-service | 69 | 91,5 % | 92,4 % | 82,3 % | atteint |
| user-service | 41 | 89,9 % | 90,4 % | 74,6 % | atteint |
| commande-service | 32 | 73,7 % | 77,4 % | 70,5 % | atteint |
| intervention-service | 72 | 88,8 % | 89,1 % | 79,2 % | atteint |
| reporting-service | 67 | 93,7 % | 92,3 % | 70,9 % | atteint |
| incident-service | 130 | 88,6 % | 90,5 % | 80,1 % | atteint |
| campagne-service | 77 | 88,4 % | 89,0 % | 75,1 % | atteint |
| simulator | 56 | 73,0 % | 76,0 % | 65,9 % | atteint |
| ia-service (pytest) | 54 | 85 % | n/d | n/d | atteint |
| frontend (Jest) | 160 | 57,4 % | n/d | 47,3 % | **non atteint** |

Le frontend est sous le seuil (composants de pages peu testés, carte Leaflet, STOMP) : c'est le principal chantier de couverture.

## Charge : 500 Porteurs pendant 5 minutes (BNF1)

**Méthode.** `python infra/charge/preparer.py <dépôt> <dossier>` écrit un `charge.env` (secrets aléatoires propres au test) et
un `charge.json` : le compose du dépôt, sans `container_name`, avec `SIMULATEUR_NOMBRE_PORTEURS=500`. Puis
`docker compose -p porteur-charge --env-file charge.env -f charge.json up -d --build` lance une **pile jetable** (volumes
`porteur-charge_*`) pendant que la pile réelle est arrêtée (`docker stop`, volumes intacts). `infra/charge/mesurer.sh` échantillonne
toutes les 30 secondes (nombre de mesures en base, retard des groupes Kafka sur `mesures`, CPU des services, mémoire) et force une
panne batterie en cours de route. Le simulateur crée lui-même les 500 Porteurs dans le service Parc (comptes MQTT compris), accélération x288,
une mesure par Porteur toutes les 5 s.

**Résultats (une exécution, 367 s de mesure) :**

| Mesure | Résultat |
| --- | --- |
| Création de 500 Porteurs (API Parc + comptes MQTT) | 65 s (de 00:59:04 à 01:00:08 UTC) |
| Débit de mesures enregistrées | 94,7 à 104,3 mesures/s selon l'échantillon, cible 100/s (500 / 5 s) |
| Retard des consommateurs Kafka sur `mesures` | 0 à chaque échantillon, tous groupes confondus |
| Erreurs du simulateur | 0 |
| Mémoire totale des conteneurs | de 5,9 à 6,0 Go sur 7,6 Go disponibles |
| Processeur | ia-service autour de 100 % d'un cœur en permanence ; les autres services de 0,5 à 60 % par pointes |
| Resynchronisation des ACL MQTT (`POST /api/parc/mqtt/resynchronisation?forcer=true`) | 36,5 s pour 500 comptes ; les Porteurs se reconnectent ensuite (débit ramené à ~75/s pendant une minute, puis ~98/s) |

**Latence mesure → alerte** (panne batterie forcée sur 31 Porteurs, puis 30 de plus ; durée entre l'horodatage de la mesure qui
franchit le seuil et l'ouverture de l'alerte en base, mesurée côté serveur) :

| Alerte | Échantillons | Moyenne | Médiane | Maximum | Sous 3 s |
| --- | ---: | ---: | ---: | ---: | ---: |
| Batterie faible (< 20 %) | 32 | 0,50 s | 0,41 s | 2,93 s (95e centile 1,39 s) | 32 sur 32 |
| Batterie critique (< 10 %) | 35 | 0,71 s | 0,41 s | 4,33 s | 32 sur 35 |

**Ce que cela montre et ne montre pas.** Sur cette machine, le débit cible de BNF1 est tenu sans retard cumulé. L'objectif « alerte en
moins de 3 secondes » est tenu pour toutes les alertes « Batterie faible » mesurées mais **pas pour toutes** les alertes
« Batterie critique » (3 sur 35 au-dessus, jusqu'à 4,3 s) : il n'est donc pas démontré à 100 %. L'horodatage de départ est celui du
simulateur, avant sa publication MQTT, et l'arrivée est l'écriture en base : la poussée STOMP vers le navigateur n'est pas incluse.
Une seule exécution de 5 minutes, sur une seule machine, avec les 17 conteneurs dessus : ce n'est ni un test de montée en charge
ni une preuve de scalabilité (BNF2). ia-service, qui sature un cœur, est le premier candidat à examiner au-delà de 500 Porteurs.

## Vérifications en direct (pile Docker construite depuis zéro)

La pile de charge a servi de première installation propre du code actuel (volumes neufs, secrets neufs, TLS MQTT sur 8883).
Deux défauts que les tests unitaires ne voyaient pas ont été trouvés et corrigés :
`ia-service` s'arrêtait au démarrage dans Docker (le mot de passe de développement était exigé même quand `IA_BASE_URL`
était fournie) ; `infra/appliquer-secrets.ps1` construisait un tableau mal formé (en PowerShell la virgule lie plus fort que `+`)
et les scripts recevaient des variables vides. Un test a été ajouté pour chacun.

Constatations sur la pile fraîche :

- Mosquitto : le port 1883 en clair n'existe pas ; sur 8883, la connexion anonyme et le mauvais mot de passe sont refusés
  (« not authorised ») ; un client qui ne fait pas confiance à la CA du projet est refusé. Seuls 4200, 8080, 8180 et 8090 sont publiés sur l'hôte.
- Création d'un Porteur : réponse 201 avec `Cache-Control: no-store` et `motDePasseMqtt` (43 caractères) une seule fois ;
  la lecture suivante ne le contient pas ; la base ne stocke que `v1.…` (secret chiffré, version de clé). `GET /interne/mqtt/porteurs/{code}`
  via la gateway répond 403 même à un administrateur.
- Suites ignorées par défaut, exécutées sur un vrai broker isolé et un PostgreSQL jetable : `SecuriteBrokerMqttTest` (4) et
  `IdentifiantsMqttTest` (5) ; `MigrationsFlywayTest` (2) et `SchemaMigreValideParHibernateTest` (1) : 12 réussis, 0 échec.
- Non vérifié à l'écran : la bande grise de la carte « Mes écrans » et l'affichage de « 462 » sans décimale (recette 20).
- Non fait : migration de l'installation réelle de l'utilisateur (voir la fin de `docs/PROGRESSION-CORRECTIONS.md`).
