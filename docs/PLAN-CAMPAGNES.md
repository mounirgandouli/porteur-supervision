# Plan — BF12 : campagnes d'affichage TPUB

**Statut : validé le 4 novembre 2026 avec les ajustements des décisions 3 et 7 (voir § 13, « Décisions retenues »).**
Ce plan s'appuie sur le code actuel (commande-service, simulateur, telemetry-service, incident-service, gateway, frontend).
Les points qui demandent votre décision sont regroupés au § 13.

## 1. Vue d'ensemble

Un **annonceur** commande des **campagnes** : un visuel diffusé sur les écrans de Porteurs ciblés, certains jours, à certaines heures.
campagne-service planifie, déclenche les changements de contenu, **prouve** ce qui a réellement été affiché et produit le rapport de l'annonceur.

```
frontend --REST /api/annonceurs, /api/campagnes (jeton, multipart pour le visuel)--> gateway --> campagne-service (schéma « campagnes », port 8090*)
parc (Kafka) ------------------------------> campagne-service  (Porteurs, ville, type, statut administratif)
mesures (Kafka: heureSimulee, ecranActif, contenuEcran, utilisateursWifi) --> campagne-service  (horloge simulée + preuve)
statuts (Kafka) ---------------------------> campagne-service  (HORS_LIGNE)
campagne-service --REST POST /api/commandes CHANGER_CONTENU_ECRAN (compte de service)--> commande-service --MQTT--> simulateur
campagne-service --Kafka "campagnes" (interruptions, changements de statut)--> incident-service (BF11, priorité Haute)
campagne-service --PDF--> frontend (rapport annonceur)
```
\* Port à confirmer à l'étape 2 : 8090 est déjà publié par la passerelle ; je prendrai le premier port libre (8091 attendu), hors des ports publiés.

Principes (identiques aux autres services) : module Maven `backend/campagne-service`, packages `tn.tukhnanutha.campagnes.{domaine,service,web,dto,depot,securite,kafka,diffusion,commande,rapport}`,
`Clock` injecté (`horloge`), entités JPA jamais exposées, textes au vouvoiement, publication Kafka après commit, aucun accès à la base d'un autre service, contrats dupliqués (sous-ensembles).
**Schéma géré par Flyway** (`ddl-auto: validate`, schéma `campagnes` créé par Flyway) avec `MigrationsFlywayTest` et `SchemaMigreValideParHibernateTest` sur PostgreSQL réel, comme incident-service.

## 2. Heure simulée : pourquoi les créneaux la suivent

Le simulateur fait tourner une journée en quelques minutes (accélération 288 sous Docker : une journée simulée ≈ 5 minutes). Les mesures portent `heureSimulee` (HH:mm), et c'est elle qui pilote le jour/nuit, le solaire, l'affluence Wi-Fi et la consommation de l'écran.
Si les créneaux suivaient l'heure réelle, une démonstration de 10 minutes ne verrait jamais un créneau « 18:00–22:00 » ni son audience du soir : le créneau ne correspondrait pas à la physique simulée du Porteur. Les créneaux suivent donc l'**heure simulée**, comme l'audience de reporting-service (`audience_heure`).

Conséquences, à connaître :
- **Heures = heure simulée ; dates = jours réels** (fuseau `Africa/Tunis`, comme les rapports). Le simulateur n'a pas de calendrier : une campagne « du 10 au 20 novembre » dure dix jours réels, et son créneau se répète à chaque journée simulée, donc plusieurs fois par jour réel en démonstration.
- Une durée diffusée est mesurée en **temps simulé** (c'est celle du créneau) ; le rapport l'indique, et donne aussi le temps réel équivalent. Avec un matériel réel (accélération 1) les deux se confondent.
- Paramètre `campagnes.source-heure` = `SIMULEE` (défaut) ou `REELLE` (heure locale `Africa/Tunis` via l'horloge injectée), pour le jour où le matériel existe. Le reste du code ne connaît que l'interface `HorlogeDiffusion`.
- `domaine/HorlogeSimulee` (sans Spring) : mémorise la dernière `heureSimulee` observée sur le topic `mesures` et l'instant réel correspondant, puis **extrapole** entre deux mesures avec l'accélération estimée (comme `historique.py` d'ia-service). Sans mesure récente (< 60 s réelles), le temps de diffusion est suspendu pour tous.
- Un créneau peut franchir minuit (22:00–02:00) : il est stocké tel quel et découpé à l'évaluation.

## 3. Modèle métier (`domaine/`, sans Spring)

### 3.1 Entités
- **Annonceur** : nom (unique, insensible à la casse), contact (nom, e-mail, téléphone, au moins un moyen de joindre), secteur (liste fermée : Commerce, Restauration, Banque et assurance, Télécoms, Automobile, Tourisme, Institutionnel, Autre). Pas de suppression si des campagnes existent (désactivation).
- **Campagne** : annonceur, titre (3–120 car.), visuel, période `dateDebut ≤ dateFin` (≤ 366 jours, début non passé à la création), liste de **créneaux** quotidiens, **ciblage**, statut.
- **Créneau** : `debut`, `fin` (HH:mm, `debut ≠ fin`, durée ≥ 15 min, max 8 créneaux, **non chevauchants entre eux**).
- **Ciblage** (au moins un critère, exclusivement écran A/B/C) : `villes` ; `types` ⊂ {A, B, C} ; `porteurs` (liste de codes). Les critères se **cumulent en union** ; un type D est toujours exclu (affiché dans l'aperçu « n'a pas d'écran »). L'ensemble des écrans est **résolu à chaque évaluation** depuis le registre du parc : un Porteur ajouté ensuite dans une ville ciblée est servi, un RETIRE sort.
- **Visuel** : voir § 7.

### 3.2 Statuts et transitions

```
BROUILLON --valider (conflits vérifiés)--> PLANIFIEE --(date de début atteinte)--> EN_COURS --(date de fin dépassée)--> TERMINEE
     ^                                        |  \--------------- suspendre --------------> SUSPENDUE <-- suspendre --/
     \---------- repasser en brouillon -------/                                              |
                                              <-------------------- reprendre ---------------/
```
- `valider` : BROUILLON → PLANIFIEE si les données sont complètes (visuel, créneau, ciblage non vide, **au moins un écran résolu**) et **sans conflit** ; sinon `OperationRefuseeException` → 409 avec la liste des conflits.
- Passages PLANIFIEE → EN_COURS → TERMINEE : tâche planifiée sur la date réelle (`@Scheduled` + rattrapage au démarrage), idempotente. Une campagne dont la fin est déjà passée à la validation est refusée.
- `suspendre` (depuis PLANIFIEE ou EN_COURS) : arrête les créneaux, **rétablit le contenu par défaut** sur les écrans servis, garde les résultats déjà acquis. `reprendre` : revient à PLANIFIEE (la tâche la remet EN_COURS si les dates s'y prêtent) **après revérification des conflits**.
- Modification : complète en BROUILLON ; en PLANIFIEE il faut d'abord repasser en brouillon ; en EN_COURS seules la suspension et la **prolongation de la date de fin** (avec contrôle des conflits) sont permises ; TERMINEE est figée. Suppression : BROUILLON jamais validé seulement.
- Toute transition interdite : `OperationRefuseeException` → 409, comme ailleurs.

### 3.3 Détection des conflits (`domaine/DetecteurConflits`)
Deux campagnes **entrent en conflit** sur un écran lorsque, simultanément : (a) leurs périodes de dates se recoupent ; (b) leurs créneaux se recoupent sur l'axe 24 h (en tenant compte du passage de minuit) ; (c) l'écran est dans l'ensemble résolu des deux. Seules les campagnes **PLANIFIEE et EN_COURS** (et celle qu'on valide) comptent ; BROUILLON, TERMINEE et SUSPENDUE n'occupent pas l'écran.
Résultat : pour chaque campagne en conflit, la liste des **écrans concernés** (code, ville) et les **créneaux qui se chevauchent** (« 18:00–20:00 »). Deux créneaux contigus (fin = début) ne sont pas un conflit.
- `POST /api/campagnes/{id}/verification` : aperçu sans effet (écrans résolus + conflits), appelé par le formulaire avant « Valider ».
- `POST /api/campagnes/{id}/validation` : refait la détection **dans la même transaction que le changement de statut, sous le verrou en mémoire** (un seul service, comme incident-service) ; conflit → 409 et statut inchangé. Pas de dérogation en v1 (§ 13).

### 3.4 Planification des commandes (`domaine/PlanDiffusion`)
Fonction pure `contenuAttendu(écran, instantRéel, heureDiffusion) → Optional<campagne>` : la campagne EN_COURS dont la date est celle du jour réel et dont un créneau contient l'heure de diffusion, sinon « contenu par défaut ». Sans conflit validé, il y en a au plus une ; en cas d'incohérence résiduelle (écran ajouté dynamiquement à une ville), la **plus ancienne campagne validée** l'emporte et un avertissement est journalisé.

## 4. Diffusion automatique

Approche **état voulu / état observé** (robuste aux redémarrages, aux commandes refusées et aux rejeux), pas une simple minuterie :

1. `diffusion/ReconciliationDiffusion` (`@Scheduled`, 5 s réelles) calcule, pour chaque écran ciblé, le contenu voulu (§ 3.4) et le compare au `contenuEcran` **observé** dans la dernière mesure.
2. Différence → envoi d'une commande `CHANGER_CONTENU_ECRAN` (`contenuId` = `camp-<id>` ou le contenu par défaut `campagne-standard`) à commande-service. **Début de créneau** et **fin de créneau** sont donc le même mécanisme (le contenu par défaut est rétabli à la fin).
3. Anti-répétition : une commande en vol (ENVOYEE/ACCUSEE) n'est pas doublée ; en cas de ECHOUEE/EXPIREE ou de refus (409 : hors ligne, maintenance), nouvel essai après `campagnes.delai-nouvel-essai` (60 s réelles, progressif jusqu'à 5 min), sans limite tant que le créneau dure — le temps non diffusé est simplement compté comme interruption (§ 6).
4. Table `commande_diffusion` (campagne, Porteur, contenu voulu, identifiant de commande, statut, tentatives, dernier motif) : sert à l'idempotence, à l'affichage « envoyée / confirmée / échouée » dans la fiche de campagne et à la preuve (une commande exécutée n'est **pas** une preuve : seule la télémétrie l'est).
5. Écrans recevant les commandes : `Authorization` = jeton du **compte de service** `campagne-service` (client Keycloak confidentiel, `client_credentials`). Ses droits sont limités (§ 8).
6. À la suspension, terminaison ou retrait du Porteur du ciblage, le même mécanisme rétablit le défaut ; un Porteur RETIRE ou EN_MAINTENANCE n'est pas commandé (commande-service refuserait).
7. Au démarrage, rien n'est supposé : la première passe relit l'état observé (la dernière mesure par Porteur est rechargée en consommant `mesures` depuis les 2 dernières minutes).

Le contenu est identifié par `contenuId`, que le simulateur affiche tel quel (aucun transfert du visuel vers le simulateur : l'image est la propriété de la plateforme ; sur matériel réel un `contenuId` référencera le visuel que l'écran téléchargera via une URL signée — hors périmètre).

## 5. Preuve de diffusion

**Télémétrie.** Le contrat MQTT/Kafka transporte déjà `contenuEcran` (Porteur → commande, borne `ecranActif`, `utilisateursWifi`, `heureSimulee`). Le simulateur sait déjà répondre à `CHANGER_CONTENU_ECRAN` et publier le contenu affiché ; je vérifierai à l'étape 5 qu'il le publie **à chaque mesure**, qu'il revient bien au contenu par défaut après un redémarrage de l'écran (redémarrage du cœur ECRAN) et qu'un écran éteint par panne ou par horaire est distingué (`ecranActif=false`). Un petit ajustement du simulateur sera décrit dans le commit s'il est nécessaire.

**Règle de comptage** (`domaine/EvaluateurDiffusion`, sans Spring, tick de 5 s réelles sur l'état connu) — pour une paire (campagne, écran) dans un créneau de la campagne, le temps est :
- **prévu** : tout le temps simulé du créneau où l'écran est ciblé et non RETIRE ;
- **diffusé** si et seulement si, simultanément : statut administratif EN_SERVICE (ni PLANIFIE, EN_MAINTENANCE, RETIRE) ; pas HORS_LIGNE et dernière mesure < 60 s ; `ecranActif = true` ; **`contenuEcran` = le contenu de la campagne** ;
- sinon **interruption**, avec une cause : `HORS_LIGNE`, `ECRAN_ETEINT`, `MAINTENANCE` (maintenance ou retrait), `CONTENU_NON_AFFICHE` (le bon contenu n'est pas encore/plus affiché : commande en attente, échouée ou écran redémarré), `PANNE` (écran éteint **alors qu'une alerte ECRAN_ACTIF ou un `pannes` ECRAN est actif** : l'écran est éteint par défaut matériel, distinct d'un extinction volontaire — source : `alertes`/`statuts`).
Un créneau commencé avant l'arrivée de la première mesure produit d'abord `CONTENU_NON_AFFICHE`, ce qui chiffre honnêtement le délai de mise en route de la commande.

**Interruptions** (table `interruption_diffusion`) : début, fin, **durée simulée et durée réelle**, cause, campagne, Porteur. Une interruption est **ouverte** à la première évaluation défavorable et **fermée** au retour des conditions ; les micro-coupures < `campagnes.interruption-minimale` (30 s simulées) sont comptées dans le temps non diffusé mais ne sont pas listées.
Résumé horaire dans `diffusion_horaire` (campagne, Porteur, jour réel, heure simulée : secondes prévues, secondes diffusées, somme et nombre de mesures Wi-Fi) — mise à jour idempotente par `ON CONFLICT`, les évaluations reprennent depuis l'instant de la dernière évaluation enregistrée (pas de double comptage en cas de redémarrage ; au plus un pas de 5 s est perdu).

**Audience estimée** : sur le **temps réellement diffusé**, moyenne des `utilisateursWifi` du Porteur ; l'audience de la campagne = somme sur les écrans de ces moyennes (même méthode que l'audience de reporting-service), complétée par les **utilisateur·heures** (moyenne × heures diffusées). C'est une estimation par connexions Wi-Fi, pas un comptage de regards : le rapport le dit.

## 6. Lien avec BF11 (incidents)

- campagne-service publie sur le topic `campagnes` (clé = code du Porteur) l'événement `INTERRUPTION_DEBUT` / `INTERRUPTION_FIN` (campagne, titre, annonceur, cause, instants) **seulement pour la cause `ECRAN_ETEINT` et `PANNE`** — un écran éteint pendant qu'une campagne est en cours (après 60 s réelles consécutives pour éviter les battements).
- incident-service lit `campagnes` (groupe `incident-service-campagnes`, `latest`, tolérant aux doublons grâce à l'identifiant d'interruption) et, au début de l'interruption :
  - si le Porteur a un incident actif (OUVERT, ACQUITTE, EN_INTERVENTION, ou RESOLU avant clôture) : sa priorité monte à **Haute au moins** (jamais abaissée, échéances SLA recalculées comme pour toute hausse de priorité), et une entrée de chronologie `CAMPAGNE` est ajoutée : « Écran éteint pendant la campagne « {titre} » ({annonceur}) » ;
  - sinon : un incident Haute est ouvert pour ce Porteur avec la même mention (§ 13, décision 6).
- Domaine de l'entrée : métrique écran (donc visible pour TPUB, TPOT, ADMIN, OPERATEUR, DIRECTION ; masquée aux filiales d'autres domaines, comme les alertes d'écran). Le technicien assigné voit le motif (comme les raisons).
- Publication du `IncidentDto` existante inchangée (la mention est dans la chronologie ; ajout d'un champ `campagnes` informatif seulement si nécessaire à la recette).
- Limite assumée : pas d'outbox atomique (comme le reste du projet) ; la fin d'interruption est rediffusée tant que l'incident n'est pas résolu.

## 7. Visuel téléversé

- `POST /api/campagnes/{id}/visuel` (multipart, un fichier, BROUILLON seulement). Contrôles côté serveur, indépendants de l'extension et du `Content-Type` envoyés par le client :
  - **formats : PNG et JPEG uniquement** (signature d'en-tête vérifiée, puis lecture par `ImageIO` ; pas de SVG ni WebP pour éviter le XML/script embarqué et un décodeur supplémentaire) ;
  - **taille : 5 Mo max** ; **dimensions : 640 × 360 minimum, 4096 × 4096 maximum**, rapport entre 1:3 et 3:1 ; une image qui ne se décode pas est refusée (400) ;
  - le fichier est **ré-encodé** (suppression des métadonnées EXIF, des blocs additionnels) avant stockage, ce qui neutralise les fichiers polyglottes ;
  - nom de stockage = UUID aléatoire ; le nom d'origine n'est jamais utilisé comme chemin (anti-traversée), il est gardé en base pour l'affichage ; empreinte SHA-256 stockée.
- Stockage sur un **volume Docker nommé** `campagnesdata` monté sur `/donnees/visuels` (variable `CAMPAGNES_DOSSIER_VISUELS`) ; jamais dans l'image ni dans la base ; sauvegarde à prévoir avec la base (noté dans la documentation).
- Lecture : `GET /api/campagnes/{id}/visuel` (authentifié, mêmes rôles de lecture, `Cache-Control: private`, `X-Content-Type-Options: nosniff`). Pas d'URL publique.
- Limites en amont : `spring.servlet.multipart.max-file-size=5MB` côté service, **`client_max_body_size 6m` sur `/api/campagnes` dans `infra/nginx/nginx.conf`** (6 Mo, le défaut de 1 Mo bloquerait le téléversement), et vérification que la passerelle ne plafonne pas le corps.
- Test unitaire du contrôleur de fichiers sur : PNG valide, JPEG valide, faux PNG (texte renommé), image trop grande/petite, > 5 Mo, SVG, double extension, nom `../..`.

## 8. Sécurité et rôles

| Action | ADMIN | RESPONSABLE_FILIALE **TPUB** | OPERATEUR | DIRECTION | autres responsables | TECHNICIEN |
|---|---|---|---|---|---|---|
| Annonceurs et campagnes : créer, modifier, valider, suspendre | oui | oui | non | non | **403** | **403** |
| Lire annonceurs, campagnes, résultats, rapport PDF | oui | oui | oui | oui | **403** | **403** |

- Le « TPUB » est lu dans la revendication `filiale` du jeton (même `Filiale` que les autres services, avec ECRANS). Un responsable d'une autre filiale n'a aucun accès → 403 sur toute la route et pas de menu ; cohérent avec « TECHNICIEN n'a aucun accès aux alertes » (pas de 404 : le service entier est interdit, pas une ressource hors périmètre).
- Compte de service **`campagne-service`** (client Keycloak confidentiel, `client_credentials`, secret `CAMPAGNES_CLIENT_SECRET` dans `.env`, rôle technique `DIFFUSION_CAMPAGNES`). Aucun droit sur les autres routes. Dans commande-service, ce rôle n'est accepté que pour `POST /api/commandes` de type `CHANGER_CONTENU_ECRAN` (vérification de `azp=campagne-service` et du type dans la règle, pas seulement du rôle), et son lecteur d'état Porteur reçoit le même traitement (à étudier à l'étape 4 : la lecture de l'état du Porteur par commande-service se fait aujourd'hui avec le jeton de l'appelant).
- Script idempotent `infra/keycloak/activer-campagnes.sh` pour un realm existant (leçon du commit 7b32b34 : champ par champ, vérification des rôles du compte de service), et `generer-realm.py` mis à jour. Pas de nouveau compte de démonstration (resp.tpub, admin, operateur, direction suffisent).
- Les commandes de diffusion apparaissent dans l'historique de commande-service avec l'auteur `service-account-campagne-service` et dans `GET /api/commandes` pour les rôles qui lisent déjà les commandes.
- Aucun secret dans les journaux ; les visuels ne sont jamais interprétés (pas de rendu côté serveur au-delà du décodage `ImageIO`).

## 9. Rapport annonceur (PDF)

`GET /api/campagnes/{id}/rapport?format=pdf` (rôles de lecture ; `GET /api/campagnes/{id}/resultats` renvoie les mêmes données en JSON pour l'écran). OpenPDF et JFreeChart comme reporting-service (versions dans le pom parent, polices DejaVu du JRE, AWT headless). Contenu :
1. En-tête : annonceur, campagne, période, créneaux, ciblage, statut, date de génération (`Africa/Tunis`), note sur l'heure simulée.
2. Chiffres clés : **heures diffusées** / **heures prévues** → **taux de diffusion** ; écrans ciblés ; audience estimée ; nombre et durée des interruptions.
3. **Heures diffusées par ville** (tableau + barres) puis **par écran** (code, ville, type, prévu, diffusé, taux, interruptions).
4. **Audience estimée** par ville et totale (méthode expliquée en une phrase).
5. **Interruptions** : Porteur, ville, cause, début, fin, durée.
6. Traçabilité : les commandes envoyées, confirmées, en échec ; mention que « la diffusion est établie par la télémétrie des Porteurs ».
Le PDF est généré à la demande (aucune copie stockée) ; sa lecture est vérifiée par `PdfTextExtractor` dans `RapportAnnonceurTest`, comme `ExportTest`. Excel et envoi par e-mail ne sont pas demandés (hors périmètre).

## 10. API REST (via la passerelle : route `Path=/api/annonceurs/**,/api/campagnes/**`, variable `SERVICES_CAMPAGNES_URL`)

| Méthode et chemin | Rôles | Rôle |
|---|---|---|
| `GET/POST /api/annonceurs`, `GET/PUT /api/annonceurs/{id}` | lecture : ADMIN, TPUB, OPERATEUR, DIRECTION ; écriture : ADMIN, TPUB | Annonceurs |
| `GET /api/campagnes?statut=&annonceur=&ville=` | lecture | Liste (avec avancement et taux de diffusion) |
| `POST /api/campagnes`, `PUT /api/campagnes/{id}` | écriture | Création et modification (brouillon) |
| `POST /api/campagnes/{id}/visuel`, `GET /api/campagnes/{id}/visuel` | écriture / lecture | Téléversement et lecture du visuel |
| `POST /api/campagnes/{id}/verification` | écriture | Aperçu : écrans résolus et conflits |
| `POST /api/campagnes/{id}/validation`, `/suspension`, `/reprise`, `/brouillon` | écriture | Transitions |
| `PATCH /api/campagnes/{id}/fin` | écriture | Prolongation (campagne en cours) |
| `DELETE /api/campagnes/{id}` | écriture | Suppression d'un brouillon |
| `GET /api/campagnes/{id}/resultats`, `/rapport?format=pdf` | lecture | Résultats et PDF |
| `GET /api/campagnes/ecrans?villes=&types=` | écriture | Écrans correspondant à un ciblage (aide du formulaire) |

Erreurs : 400 (données ou fichier invalides), 403, 404, 409 (statut ou conflit, avec le détail), 503 (commande-service injoignable n'empêche pas de planifier : l'envoi est repris par la réconciliation). Documentation dans `docs/api.md`.

## 11. Frontend (`features/campagnes`, Angular 18, composants autonomes)

- `core/api/campagnes.service.ts` (REST, téléversement multipart, téléchargement du PDF en blob comme `rapports.service.ts`), types dans `core/modeles.ts`, stub `*.testing.ts`.
- Permissions : `lireCampagnes` (ADMIN, TPUB, OPERATEUR, DIRECTION), `gererCampagnes` (ADMIN, TPUB) ; garde `exigerPermission` ; menu « Campagnes » (dans le menu réduit du responsable TPUB aussi).
- Pages : **Annonceurs** (liste + formulaire), **Campagnes** (liste filtrable avec statut, avancement et taux), **Fiche / formulaire** (visuel avec aperçu, période, créneaux ajoutables, ciblage par villes/types/liste, bouton « Vérifier les conflits » qui affiche les écrans concernés, boutons Valider/Suspendre/Reprendre), **Résultats** (chiffres clés, par ville et par écran, interruptions, bouton « Télécharger le rapport PDF »).
- Les libellés réels seront relevés dans l'interface livrée pour la recette manuelle (étape 8).

## 12. Tests

- **Domaine (JUnit pur)** : `DetecteurConflits` (périodes, créneaux contigus/chevauchants, passage de minuit, écran en commun partiel, statuts qui n'occupent pas l'écran) ; `Campagne` (transitions et refus) ; `Creneau` (validation, découpage minuit) ; `PlanDiffusion` ; `HorlogeSimulee` (extrapolation, saut de minuit, perte de mesures) ; `EvaluateurDiffusion` (EN_SERVICE/écran allumé/contenu, chaque cause d'interruption, micro-coupure, prévu vs diffusé, reprise sans double comptage) ; `CalculAudience` ; `ControleVisuel`.
- **Service** avec `HorlogeReglable`, faux Envoi de commandes et fakes Kafka en mémoire (H2, Kafka/MQTT désactivés) : réconciliation (début, fin, commande refusée puis rejouée, suspension), rejeu des mesures, événements incidents publiés.
- **Sécurité** `SecuriteCampagnesTest` : 401/403/2xx par rôle, TPUB vs autre filiale, ADMIN seul à tout faire ; `GatewayTest` : routes `/api/campagnes` et `/api/annonceurs` routées. Postgres seulement : `MigrationsFlywayTest` et `SchemaMigreValideParHibernateTest`.
- **API** `CampagnesApiTest` : cycle complet, 409 avec la liste des conflits, téléversements valides et invalides ; `RapportAnnonceurTest` (PDF relu).
- **incident-service** : tests de domaine (relèvement à Haute, jamais abaissé, SLA recalculé, doublon ignoré, incident créé si absent) et `IncidentsApiTest` (périmètre de la mention).
- **commande-service** : droit du compte de service limité à `CHANGER_CONTENU_ECRAN`.
- **Frontend (Jest)** : service, permissions, formulaire de conflits, rendu des résultats.
- Vérification de bout en bout dans Docker **sans jamais `docker compose down -v`**. Je n'annoncerai « réussi » que pour les commandes réellement exécutées.

## 13. Décisions retenues (4 novembre 2026)

Les dix points ci-dessous sont celles du plan initial ; les écarts validés sont :
- **Décision 3 (ciblage figé)** : à la validation, l'union des critères (villes, types A/B/C, liste de Porteurs) est résolue **une fois** et la liste des écrans est **figée dans la campagne** (table `campagne_ecran`, affichée dans la fiche). Un Porteur ajouté ensuite n'y entre pas sans modifier la campagne (retour en brouillon puis nouvelle validation). Les conflits (§ 3.3) et la diffusion (§ 4) travaillent sur cette liste figée ; un écran RETIRE ou en maintenance reste dans la liste mais n'est pas commandé (temps prévu non diffusé, cause `MAINTENANCE`). Les § 3.1, 3.4 et 4 se lisent avec « liste figée » à la place de « résolu à chaque évaluation ».
- **Décision 7 (extinction nocturne)** : vérifié dans le simulateur (`PorteurVirtuel.ecranAllume()` = type avec écran, pas de panne ECRAN, batterie au-dessus du seuil de survie) : **aucune extinction horaire légitime**, donc aucun créneau à refuser à la validation, et toute extinction pendant une campagne en cours (`ECRAN_ETEINT`, `PANNE`) déclenche BF11. Si une extinction programmée est ajoutée un jour, il faudra la déclarer dans `domaine/HorairesExtinction`.
- **Décision 6** : sans incident actif, un incident Haute est ouvert (retenu).

## 13 bis. Décisions du plan initial

1. **Heures simulées, dates réelles** (§ 2), avec le paramètre `campagnes.source-heure`. D'accord ?
2. **Pas de dérogation aux conflits** : la validation est refusée tant qu'un conflit existe (l'utilisateur ajuste créneaux ou ciblage). Alternative : permettre `forcer=true` pour ADMIN avec une règle de priorité entre campagnes ; plus complexe, non demandée.
3. **Ciblage dynamique** (les villes/types sont résolus à chaque évaluation) et **union** des critères. Alternative : figer la liste des écrans à la validation.
4. **PNG et JPEG seulement**, 5 Mo, 640 × 360 à 4096 × 4096, ré-encodés. Faut-il aussi accepter WebP ou une vidéo courte (non prévu) ?
5. **Compte de service avec rôle technique limité** au changement de contenu (§ 8) plutôt qu'un compte avec le rôle OPERATEUR. Plus de travail dans commande-service, mais le privilège minimal.
6. **Écran éteint sans incident actif** : ouvrir un incident Haute (proposé), ou seulement relever un incident existant. Le texte demandé (« fait passer l'incident du Porteur en priorité Haute au moins ») suppose qu'il existe ; sans incident, un écran éteint en pleine campagne payée passerait inaperçu, d'où ma proposition.
7. **Écran éteint par horaire simulé** : si le simulateur éteint légitimement l'écran la nuit (à vérifier à l'étape 5), un créneau nocturne produira des interruptions `ECRAN_ETEINT` et donc des incidents. Proposé : seules les interruptions `ECRAN_ETEINT` **hors horaire d'extinction normal** déclenchent BF11 (les autres restent comptées en non-diffusé), ou bien on déconseille ce créneau à la validation.
8. **Tarification, facturation, envoi du rapport par e-mail, Excel, vidéo, enchères/priorités entre annonceurs** : hors périmètre de BF12.
9. **Nouveau port non publié** (service interne derrière la passerelle) et nouveau volume `campagnesdata` ; seul `nginx.conf` change côté publication (`client_max_body_size`). Acceptable ?
10. **Rapport annonceur à la demande, sans copie stockée** ; reporting-service n'ingère pas les campagnes en v1 (pas de section dans le Tableau de bord / les espaces).

Hors périmètre : multi-instances (verrou et horloge en mémoire, comme incident-service), outbox atomique, certificat client MQTT, matériel réel (URL signée de téléchargement du visuel).

## 14. Étapes et commits (un commit par étape, tests du module à chaque étape)

0. `docs/PLAN-CAMPAGNES.md` (ce document) — après votre validation.
1. **Domaine** Spring-free de campagne-service + module Maven + tests (conflits, créneaux, transitions, plan, horloge simulée, évaluateur, contrôle du visuel).
2. **Persistance Flyway, API REST, sécurité, téléversement et stockage du visuel**, Dockerfile, volume, compose, route de la passerelle, `nginx.conf`, `.env.example`, tests de sécurité et Postgres.
3. **Ingestion Kafka** (`parc`, `mesures`, `statuts`, `alertes`), `HorlogeSimulee`, statuts automatiques par date.
4. **Diffusion automatique** : client commande-service, compte de service Keycloak + script idempotent, adaptation de commande-service, réconciliation.
5. **Preuve de diffusion** : évaluateur branché, interruptions, agrégats, résultats ; ajustement du simulateur si nécessaire.
6. **Lien BF11** : topic `campagnes`, consommateur et domaine dans incident-service, tests.
7. **Rapport annonceur PDF** et endpoint de résultats.
8. **Frontend** : service, pages, permissions, tests Jest.
9. **Documentation et recette** : `cahier-des-charges.md` (BF12, matrice des rôles, plan de recette), `messages.md`, `api.md` et `RECETTE-MANUELLE.md` (test manuel détaillé avec les libellés réels de l'interface livrée).

Ordre de recette manuelle prévu (étape 9) : resp.tpub crée un annonceur → crée une campagne avec visuel → deux campagnes conflictuelles, écrans listés → validation → créneau à l'heure simulée, contenu changé sur les écrans (commande visible dans « Commandes ») → fin de créneau, retour au contenu par défaut → forçage d'une panne écran (`Pannes de démonstration`) pendant la campagne → interruption enregistrée et incident Haute avec la mention → réparation → rapport PDF avec heures, taux, audience, interruptions → admin et direction lisent, resp.aerolink reçoit 403.
