# Progression des corrections (objectif : 12 éléments de NOUVEAUTES.md ≥ 18/20)

Reprendre au premier point non coché. Un commit par phase. Jamais de `docker compose down -v`, aucune donnée supprimée, aucun push.

## Environnement de test
- Pas de Maven ni de Java 21 sur la machine : le backend se teste dans Docker
  `docker run --rm -v <depot>:/work -v ~/.m2:/root/.m2 -w /work/backend maven:3.9-eclipse-temurin-21 mvn -B -ntp test`
  (ajouter `-pl <service> -am -Dtest=...` pour un test ciblé).
- Frontend : `npm test` (pas d'option `--watch`), `npm run build`. ia-service : `python -m pytest`.

## Phase 0 — État de départ
- [x] Backend (mvn test) : gateway 8, parc 36 (3 ignorés), telemetry 50→51 après correction, alert 64, user 22, commande 28→29, intervention 25, reporting 53 — `PredictionsRapportTest` passe
- [x] Simulateur : 48/49 au départ (test `PorteurVirtuelTest` périmé : AUCUNE restaure l'état complet, batterie à 80 %) → corrigé, 49/49
- [x] Frontend : 85/86 au départ (test `detail-porteur` périmé : bouton « Panne capteurs météo », message « Restauration complète ») → corrigé, 86/86 ; `npm run build` OK
- [x] ia-service : 32/32 passent
- [x] `PredictionsRapportTest` : vert (le journal de NOUVEAUTES.md était antérieur à sa modification). Autre échec corrigé : `DemoControllerTest.uneDemandeInvalideDonne400` (message d'énumération)

## Phase 1 — Nettoyage et documentation interne
- [x] .gitignore couvrait déjà logs/output/tmp et aucun n'était suivi (rien à `git rm --cached`) ; PDF en double supprimé ; `cahier-des-charges-mounir.md` supprimé après report de son seul passage manquant (« Hors périmètre de ces ajouts ») dans docs/cahier-des-charges.md
- [x] `/user/queue/alertes` corrigé

## Phase 2 — Sécurité MQTT / anti-usurpation
- [x] Réconciliation par écarts (tour complet seulement au démarrage / à la demande), une connexion d'administration réutilisée, aucun verrou de ligne pendant l'appel au broker, compte créé juste après le commit — `ReconciliationMqttTest` (tour sans écart = 0 appel broker)
- [x] Simulateur : reconnexion hors verrou (pool de 8 threads), attente progressive 1 s→60 s + aléa par Porteur — `ReconnexionPorteursTest`
- [x] Resynchronisation ACL/rôles : `POST /api/parc/mqtt/resynchronisation` (ADMIN, `?forcer=true`) + `roles.json` partagé ; testée sur le vrai broker d'essai. **Bug trouvé et corrigé par ce test** : la première version retirait toutes les ACL du rôle d'administration avant de les réécrire et se bloquait elle-même
- [x] Mot de passe `.env` modifié : `initialiser.py` met à jour le compte existant, n'écrit que s'il y a un changement — `infra/mosquitto/test_initialiser.py` (8 tests)
- [x] Version de clé AES (`v<version>.…`, ancien format lu comme v1, `MQTT_CLE_VERSION` / `MQTT_CLES_ANTERIEURES`) + rechiffrement automatique + test de rotation
- [x] Plus d'empreinte dans `textdescription` ; l'alignement est mémorisé en base (`identifiant_mqtt.alignee`) pour ne pas couper les sessions des Porteurs (autre défaut trouvé par le test sur le vrai broker : `modifyClient` déconnecte le client)
- [x] Développement sans `.env` : démarrage refusé avec un message qui nomme la variable (`ConfigurationMqttTest`), défauts documentés dans `docs/mqtt.md`
- [x] TLS : `generer-certificats.py` (CA + serveur), Mosquitto sur 8883 seulement, tous les clients en `ssl://` avec CA épinglée. Vérification en direct : phase 9
- [x] Accusés de commande : contrôle topic ↔ Porteur de la commande + topic strict `porteurs/{code}/commandes/ack` — `CommandeControllerTest.unAccuseRecuSurLeTopicDUnAutrePorteurEstRejeteParLeClientMqtt`
- Reste pour la phase 9 : tester en direct le TLS et le temps d'un tour de réconciliation avec 500 Porteurs

## Phase 3 — Secrets
- [x] `GESTION_UTILISATEURS_CLIENT_SECRET`, `KEYCLOAK_ADMIN(_PASSWORD)`, `POSTGRES_PASSWORD` dans `.env` / `.env.example` / `generer-secrets.ps1` (qui complète désormais un `.env` existant sans toucher aux valeurs ; testé sur une copie du vrai `.env`) ; partout : Compose, realm JSON, `generer-realm.py`, scripts Keycloak, `application.yml` des 7 services, ia-service (`main.py`, URL construite depuis `POSTGRES_PASSWORD`)
- [x] Échappement JSON des scripts (`json_echapper`, fonction caractère par caractère) — **le test a montré que la première version (`${v//\/…}`) ne protégeait pas les barres obliques inverses** ; 16 cas dans `infra/test_secrets_depot.py`
- [x] Realm déjà importé : `infra/keycloak/mettre-a-jour-secrets.sh` + `infra/postgres/changer-mot-de-passe.sh` + `infra/appliquer-secrets.ps1`, documentés dans `docs/securite.md` (à exécuter en phase 9 sur l'installation en cours)
- [x] Recherche de secrets en clair : test automatique sur les fichiers suivis (`infra/test_secrets_depot.py`) ; restent uniquement les comptes de démo `demo`, marqués comme tels dans `docs/securite.md`
- Reste pour la phase 9 : appliquer les nouveaux secrets à l'installation Docker en cours (`appliquer-secrets.ps1`) avant `docker compose up --build -d`

## Phase 4 — BF7 interventions et équipements
- [x] `domaine/SuiviEquipement` (sans Spring ni JPA) + `SuiviEquipementTest` (14 cas : seuils, pose courante, défauts avant/après pose, A_VERIFIER/RESOLUE/REOUVERTE, planifiée/en cours, ancienne pièce, journal, tri). **Défaut de logique corrigé au passage** : un contrôle conforme après une simple installation initiale était affiché « résolue »
- [x] Lecture directe en base, sans plafond de 500 : 3 requêtes (contrôles terminés, remplacements ouverts, journal) pour un Porteur ou pour tout le parc, quel que soit le nombre d'équipements
- [x] `terminer` : une seule méthode `terminer(id, FinIntervention, périmètre)` (et une seule dans l'entité) ; événement d'équipement daté du même instant que la fin du contrôle
- [x] Flyway (V1 schéma, V2 ancienne clé de `intervention_piece_remplacee`, V3 unicité) remplace `MiseAJourSchemaEquipements` ; baseline pour les bases existantes ; Hibernate en `validate`. Testé sur un vrai PostgreSQL jetable : base neuve, base de l'ancienne version avec doublon, et démarrage Spring avec validation du schéma (`MigrationsFlywayTest`, `SchemaMigreValideParHibernateTest`, activés par `POSTGRES_TEST_URL`)
- [x] Contrainte unique (Porteur, domaine, installation initiale) en base + capture de la violation → 409 ; test de 8 demandes simultanées (une seule réussit)
- [x] `POST /api/interventions/equipements` renvoie `EquipementDto`
- [x] Textes de suivi complets avec « intervention n° N » (plus de « # » orphelin ; doublon supprimé dans l'écran)
- [x] Domaines et seuils (3 signalements / 2 réparations) dans `application.yml` (`interventions.equipements.*`) — `EquipementsConfigurablesTest`
- [x] Import dupliqué supprimé
- [x] Tests d'API de l'inventaire par rôle : 401, ADMIN/OPERATEUR/DIRECTION, TECHNICIEN (ses contrôles), RESPONSABLE_FILIALE par domaine, SIMULATEUR 403, écriture réservée à ADMIN/OPERATEUR — `EquipementsApiTest` (11 tests)

## Phase 5 — Planificateur de tournées
- [x] Interventions écartées (assignées à un technicien désactivé ou absent de l'annuaire) comptées et affichées dans un bloc d'alerte, plus jamais ignorées (`continue` supprimé) — tests pur + composant
- [x] Techniciens désactivés exclus (`actif === false`) ; charge réelle du jour = visites du jour déjà assignées + interventions en cours (tous jours), plus le total des 500 dernières ; lecture du jour sans plafond via le nouveau filtre `GET /api/interventions?datePrevue=` (505 interventions, test backend)
- [x] Fuseau Africa/Tunis explicite : `jourTunis()` côté écran (tests à 23 h 30 UTC, juillet sans heure d'été) et `interventions.fuseau` côté serveur pour « pas dans le passé » (`PlanificationJourTest`)
- [x] Écran réécrit comme « Aide à la décision » (suggestion, pas un ordre ; limites : vol d'oiseau, pas de départ/durée/trafic) ; 18 tests frontend + 4 tests backend

## Phase 6 — BF8 IA
- [x] Fraîcheur : une prédiction périmée n'ouvre ni n'entretient d'alerte mais peut encore résoudre (`AlerteService.traiterPrediction`, `ecarter` en debug) ; tolérance d'horloge de 5 s (alert- et reporting-service) ; `CalculPredictions` ne force plus rien : le filtre `estActuelle` garantit déjà « ACTUELLE » (même règle partout) ; `IA_VALIDITE_PREDICTION_S` reste la variable unique (`.env`)
- [x] Évaluation : plancher `IA_LIGNES_REELLES_MIN` (300) sous lequel le réel n'est pas mêlé ; rappel par type de panne (`type_panne_1h`, `metriques.risque.par_type_panne`) ; second entraînement simultané → 409 (`EntrainementEnCours`) ; script déplacé dans `scripts/`
- [x] Recommandations : seuils dans `ia/domaine.py` (partagés avec le service), `None` géré sans inventer de valeur, niveau MOYEN explicité (« inspecter sans alerte »)
- [x] Complément phase 6 — silence de l'IA : sans prédiction fraîche depuis `IA_SILENCE_MIN` (5 min, `.env`), l'alerte préventive ouverte passe à « Prédiction indisponible depuis N min (dernier état connu) : … » puis est résolue au double (message de résolution explicite) ; `AlerteService.verifierSilenceIa` + `SurveillanceSilenceIa` (planifié, `IA_SILENCE_VERIFICATION_MS`) ; une prédiction fraîche efface l'indisponibilité. Le test « le silence ne résout rien » est remplacé par `sansPredictionFraicheUneAlertePasseEnPredictionIndisponiblePuisSeResout` + `uneNouvellePredictionFraicheEffaceLIndisponibilite`
- [x] Complément phase 6 — seuils uniques `IA_SEUIL_RISQUE` (70) / `IA_SEUIL_AUTONOMIE_H` (3) dans `.env` et Compose, lus par ia-service (`domaine.lire_seuils_preventifs`, démarrage refusé si invalide) et alert-service (bean `ReglePreventive`) ; tests `SeuilsPreventifsConfigurablesTest` et `test_seuils_configurables.py`. Écart corrigé : les recommandations utilisaient `risque >= 70` alors que l'alerte se déclenche à `> 70`
- Tests phase 6 (sans mode silencieux) : alert-service 68 passés / 0 échec ; reporting-service 53 / 0 ; ia-service 50 / 0

## Phase 7 — Pannes de démonstration
- [x] `DemoServiceTest` (13 cas : PARC/VILLE/TYPE, casse de la ville, écran ignoré sur type D et compté, pannes combinées sans doublon, AUCUNE, filtre sans correspondance, plafond) + simulateur : `deuxPannesSimultaneesSeCumulentSansSAnnuler` (`AbonnePannesTest`) et `deuxPannesDeDureesDifferentesExpirentChacuneALeurTour` (`PorteurVirtuelTest`)
- [x] Plafond `demo.max-commandes-groupe` (200) contrôlé avant le premier envoi : 409, rien n'est parti à moitié ; les écrans ignorés ne comptent pas
- [x] Erreurs génériques : `SimulateurInjoignableException` (message fixe, détail et adresse du broker seulement dans les journaux) ; plus de capture de toute `IllegalStateException`
- [x] Durée issue de la configuration : `demo.periode-envoi-secondes` + `GET /api/demo/configuration` (ADMIN/OPERATEUR, testé par rôle) ; l'écran calcule « 100 secondes / 5 minutes… » (`formaterDureeDemo`, testé avec une période de 10 s) ; vouvoiement (« Sélectionnez au moins… »)
- [x] Contrat `CAPTEURS_METEO` et pannes de démonstration dans `docs/messages.md`, `docs/api.md` ; ia-service : `CAPTEURS_METEO` routé vers `TEMPERATURE_C` (déjà étiquette d'anomalie), testé
- [x] `demo.enabled=false` complet (contrôleur, service, envoi MQTT, abonné Kafka, stockage) + `pannesSimulees` vide pour un responsable de filiale — `DemoDesactiveTest`, `PannesSimuleesTest`
- [x] `@Version` sur `Porteur` (`Long`, colonne par défaut 0 : un `long` primitif faisait traiter chaque nouveau Porteur comme existant et échouer) + `ReessaiOptimiste` autour de la mesure MQTT et des événements `parc`/`alertes`/`pannes`. **Défaut trouvé par les tests** : un écrivain lent peut être affamé par des écritures très rapprochées ; attente croissante ajoutée, 6 essais, et test aligné sur des événements rares
- [x] `AbonnePannesSimulees` documenté comme second consommateur du topic `pannes` (messages.md)
- Tests phase 7 : telemetry-service 74 / 0 échec ; simulateur 55 / 0 ; frontend 106 / 0 ; ia-service 51 / 0 (seule la suite du module modifié, sans Docker complet)

## Phase 8 — Cahier des charges et docs
- [x] `docs/cahier-des-charges.md` aligné sur le code : phrase périmée sur l'authentification supprimée ; architecture (appels REST synchrones réels, Eureka/Config Server/Redis/TimescaleDB/Angular Material/ngx-charts/arabe sortis de « utilisé » vers une colonne « Prévu mais non réalisé ») ; tableau de sécurité et BNF1–BNF8 avec une colonne d'état (TLS MQTT réalisé, HTTPS navigateur, audit transversal, mTLS, OpenAPI, Kubernetes, observabilité non réalisés) ; aucune revendication de conformité BNF4 complète
- [x] Avenant complété : silence de l'IA et seuils, sécurité du bus MQTT, planificateur (aide à la décision), pannes de démonstration
- [x] Recette : scénarios 20 à 26 ajoutés (défauts d'affichage, anonymat et ACL MQTT, secret affiché une fois, panne groupée et plafond, masquage pour la filiale, planificateur, silence de l'IA), tous marqués « à rejouer » ou « testé automatiquement ; à rejouer en direct » — rien n'est déclaré OK sans passage réel
- [x] Bug de recette « 462,1 » corrigé dans le code (`Redaction.personnes`, test) ; la bande grise de la carte garde son correctif (`invalidateSize` + `ResizeObserver`) mais reste **non cochée** : à confirmer à l'écran en phase 9
- [x] README, `demarrage.md` (génération des certificats TLS), `interventions.md` (planificateur à jour, filtre `datePrevue`), `api.md`, `messages.md`, `demonstrations.md`, `demarrage.md` (réglages `demo.*`)
- Tests phase 8 : reporting-service 54 / 0 échec (seul module de code modifié)

## Phase 9 — Preuves finales
- [x] Suites complètes (4 novembre 2026) : gateway 8, parc 56 (+5 ignorés), telemetry 74, alert 68, user 23, commande 29, intervention 61 (+3 ignorés), reporting 54, simulateur 55, frontend 106 (build OK), ia-service 52, infra 28 + 8 ; 0 échec. Les 8 tests ignorés ont été exécutés à part sur un vrai broker et un PostgreSQL jetable : 12 réussis. Détail dans `docs/tests.md`
- [x] Charge 500 Porteurs, 5 min, sur une pile jetable (`infra/charge/`, volumes `porteur-charge_*` supprimés ensuite, la pile réelle arrêtée puis relancée) : ~97 mesures/s pour une cible de 100, aucun retard Kafka, création des 500 Porteurs en 65 s, resynchronisation des ACL en 36,5 s. Alerte < 3 s : 32/32 pour « Batterie faible » (max 2,93 s), **32/35 seulement** pour « Batterie critique » (max 4,33 s) ; une exécution, une machine : BNF1 non démontré à 100 %
- [x] Vérifications en direct sur une installation neuve : TLS 8883 seul, anonyme et mauvais mot de passe refusés, secret affiché une fois et stocké chiffré, route interne refusée à ADMIN, 4 ports publiés. **Deux défauts trouvés et corrigés** : `ia-service` ne démarrait pas dans Docker ; `appliquer-secrets.ps1` produisait des variables vides (tests ajoutés)
- [x] Migration de l'installation réelle faite par l'utilisateur (29 comptes MQTT alignés). Suite : tous les Porteurs « Hors ligne ». **Cause : le compte de service `service-account-simulateur` avait perdu ses rôles `SIMULATEUR` et `IDENTIFIANTS_MQTT` dans Keycloak** (jeton valide mais sans rôle métier) ; le service Parc répondait 403, le simulateur ne connaissait aucun Porteur et n'émettait rien. Mosquitto (TLS, mots de passe, certificat) et telemetry-service étaient sains. Rôles rétablis ; 29/29 « En service » en moins d'une minute. Garde-fous ajoutés : `mettre-a-jour-secrets.sh` et `activer-identifiants-mqtt.sh` réaffirment les deux rôles, le simulateur nomme la cause d'un 401/403, diagnostic dans `docs/securite.md`
- [x] Bande grise de la carte corrigée : à zoom 6 les limites fixes ne couvraient que ~260 px et les tuiles étaient restreintes à ces limites ; les limites sont maintenant élargies juste assez pour que la Tunisie entière reste affichable et le zoom minimum est calculé pour que la vue tienne dedans (`reglagesPour`, 6 tests). À confirmer à l'œil après Ctrl+F5

### Après la migration (installation réelle) — 4 novembre 2026
- **Porteurs « Hors ligne »** : rôles `SIMULATEUR` et `IDENTIFIANTS_MQTT` perdus par `service-account-simulateur` (voir plus haut).
- **Page Utilisateurs « Chargement… »** : même cause racine pour `service-account-gestion-utilisateurs` (rôles `realm-management` perdus, Keycloak répondait 403 ; secrets pourtant identiques des deux côtés). **Cause racine trouvée par reproduction sur un Keycloak jetable** : `mettre-a-jour-secrets.sh` appelait `update -f '{"secret":…}'`, qui remplace la représentation du client et supprime le compte de service avec ses rôles. Corrigé (corps complet + rôles réaffirmés après les mises à jour), rôles rétablis sur l'installation réelle (liste 200, création autorisée).
- Détection : `VerificationDroits` (démarrage + `/actuator/health`), 403 expliqué, jeton oublié sur 403 ; user-service 35 tests / 0 échec ; `infra/keycloak/test-conservation-roles.sh` (Keycloak jetable, échoue sur l'ancien script, passe sur le nouveau) et garde statique dans `infra/test_secrets_depot.py` (22 / 0).

### Recette BF7 : tableau « Équipements à surveiller » (TN-SOU-001, Écran) — 4 novembre 2026
- **Diagnostic sur une copie des vraies données** (export en lecture seule, PostgreSQL jetable, vrai service puis vrai contrôleur avec le rôle OPERATEUR) : l'équipement Écran avait été remplacé le 02/11 à 02:10:13 (intervention n° 15) ; les contrôles n° 28 (fin 04/11 02:31:37) et n° 26 (fin 02:31:52) sont postérieurs, sans pièce posée : **2 réparations depuis la pose, `remplacementRecommande=true`, état REOUVERTE**. L'intervention n° 27 (Écran, en cours, `remplacement_planifie=false`) **ne bloque rien**. Le service renvoyait donc bien la ligne Écran ; je n'ai pas reproduit son absence.
- **Défauts réels trouvés dans ces données** : (1) l'Énergie de TN-SOU-001 (contrôle n° 21, réparation nécessaire, aucune pièce inventoriée) s'affichait comme « Pièce actuellement installée, référence et numéro de série suivis » : fausse impression d'un équipement suivi ; (2) le tableau triait les lignes « Résolue » en premier, repoussant la ligne Écran à recommandation sous la ligne Réseau résolue.
- Corrigé : `inventorie` (API + calcul) et phrase « Équipement non inventorié » (qui garde la phrase de seuil quand il est atteint), badge « Non inventorié » dans le tableau, tri par rang (`trierEquipements`). Tests : calcul (le cas exact, installation seule, remplacement en cours, non inventorié), API de bout en bout (équipement inventorié, deux réparations, intervention en cours, domaine non inventorié), frontend (ordre et badge). intervention-service 69 (3 ignorés PostgreSQL) / 0 échec ; frontend 117 / 0.

### Recette BF7 (test 6) : lignes vides dans « Équipements à surveiller » — 4 novembre 2026
- **Cause** : dans le gabarit du tableau, la boucle imbriquée de l'historique utilisait `track h.interventionId ?? (h.action + h.date)`. Avec l'opérateur `??`, le compilateur Angular 18 génère une variable temporaire non déclarée (`ReferenceError: tmp_2_0 is not defined`) dès qu'un historique n'est pas vide : le rendu s'arrête au milieu de la première ligne (colonne Historique vide) et **toutes les lignes suivantes restent vides**. Le service Interventions renvoyait pourtant 4 lignes complètes (vérifié sur une copie des données avec le rôle OPERATEUR) ; les tests existants n'utilisaient que des historiques vides, donc rien ne le détectait.
- **Lien avec la recette précédente** (ligne Écran « absente ») : même cause. J'avais alors vérifié l'API mais pas le rendu avec un historique réel, et mon tri n'avait fait que changer la ligne qui s'affichait avant l'exception.
- Corrigé : `track $index` ; test `affiche toutes les lignes et leur historique…` (4 équipements dont un sans défaut, historiques non vides dont une installation initiale sans numéro d'intervention, aucune cellule vide) — il échoue avec `tmp_2_0 is not defined` sur l'ancien gabarit. Frontend 118 / 0 échec ; image du frontend reconstruite, bundle déployé vérifié.

### Reste à faire par vous (installation réelle)

```powershell
# depuis la racine du dépôt ; ps-postgres et ps-keycloak tournent déjà (anciennes images)
./infra/appliquer-secrets.ps1 -AncienMotDePasseKeycloak admin     # corrigé : les variables sont maintenant transmises
docker compose up -d --build                                      # recrée tous les conteneurs (jamais « down -v »)
docker logs ps-parc --tail 30                                     # la réconciliation MQTT migre les 24 Porteurs existants
```

Si le realm existant n'a pas encore les comptes ou clients attendus, rejouer les scripts de `infra/keycloak/` (idempotents,
voir `docs/securite.md`). En cas de problème, les sauvegardes `pgdata.tgz`, `keycloakdata.tgz`, `mqttdata.tgz`,
`kafkadata.tgz` et `env-avant.bak` sont dans `porteur-supervision-v0.1\sauvegardes-avant-migration\` (elles contiennent les
anciens secrets : à supprimer une fois la migration validée).

### Notes finales par élément (estimation du réalisateur, pas une évaluation indépendante)

Aucun élément n'est présenté comme atteignant 18/20 : l'objectif dépend d'une relecture extérieure et plusieurs preuves restent partielles.

| # | Élément | Avant | Estimation | Preuves apportées | Ce qui manque pour aller plus haut |
|---|---|---:|---:|---|---|
| 1 | Sécurité MQTT | 15 | 17 | Réconciliation par écarts, ACL resynchronisables testées sur vrai broker, TLS, rotation de clé, 500 comptes en 65 s | Migration de l'installation réelle ; pas de certificat client ; resynchronisation à 500 = 36 s |
| 2 | Anti-usurpation | 17 | 17 | Contrôle topic ↔ code, accusés rejetés sur le topic d'autrui | Inchangé |
| 3 | Secrets hors dépôt | 12 | 15 | Tout en variables d'environnement, scan automatique du dépôt, scripts d'installation existante testés (échappement, construction du fichier) | Application à l'installation réelle non faite ; pas de coffre-fort |
| 4 | BF7 équipements | 13 | 16 | Logique sans Spring testée, lecture sans plafond, Flyway testé sur vrai PostgreSQL, unicité concurrente, droits par rôle | Code toujours volumineux |
| 5 | Planificateur | 14 | 16 | Écartées comptées, techniciens actifs, fuseau explicite, présenté comme aide à la décision | Pas de départ, de durée ni de trafic |
| 6 | Fraîcheur | 13 | 16 | Résolution possible si périmée, tolérance d'horloge, silence de l'IA géré, seuils uniques testés | Réglage du silence à valider en conditions réelles (scénario 26) |
| 7 | Évaluation | 16 | 17 | Plancher de lignes réelles, rappel par type de panne, 409, script rangé | Métriques fragiles tant que le simulateur est la seule source |
| 8 | Recommandations | 14 | 16 | Seuils partagés, valeurs absentes sans plantage, niveau « moyen » expliqué | Déterministe, non calibré |
| 9 | Pannes de démonstration | 12 | 16 | Tests du groupe, plafond, deux pannes simultanées (simulateur), erreurs génériques, durée issue de la configuration, `demo.enabled` complet | Parcours à l'écran non rejoué |
| 10 | Pannes simulées affichées | 13 | 16 | Masquées aux filiales et hors démo, `@Version` + réessai testé sous concurrence, consommateur documenté | Test de concurrence réaliste mais sur H2 seulement |
| 11 | Documentation | 12 | 15 | Cahier aligné avec colonne d'état, recette 20 à 26, BNF honnêtes, contrats à jour | Recette à rejouer (aucune nouvelle ligne n'est marquée OK) |
| 12 | Fichiers parasites | 6 | 17 | Nettoyage fait en phase 1, `.gitignore` | — |

## Chiffres de départ
| Module | Tests au départ |
|---|---|
| gateway | 8 |
| parc-service | 36 (3 ignorés : broker réel) |
| telemetry-service | 50/51 (1 échec corrigé) |
| alert-service | 64 |
| user-service | 22 |
| commande-service | 28 |
| intervention-service | 25 |
| reporting-service | 53 |
| simulator | 48/49 (1 échec corrigé) |
| frontend (Jest) | 85/86 (1 échec corrigé), build OK |
| ia-service (pytest) | 32 |
