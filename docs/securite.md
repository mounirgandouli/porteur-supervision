# Sécurité (BF1) : Keycloak, gateway et comptes de démo

Toute l'interface demande une connexion. La page de connexion est celle de **Keycloak** (OIDC, flux
« authorization code » avec PKCE) ; l'application ne voit jamais les mots de passe.

```
Navigateur --(connexion)--> Keycloak :8180
Navigateur --/api, /ws + jeton--> nginx :4200 --> Gateway :8080 (valide le jeton) --> parc / télémétrie / alertes / commandes / interventions
                                                                                      (revérifient le jeton et le rôle)
Simulateur --jeton du compte de service « simulateur »--> service Parc
```

**Comptes de démonstration** (realm `tukhnanutha`, mot de passe **`demo`** pour tous) :

| Identifiant | Rôle | Filiale | Ce qu'il voit et peut faire |
| --- | --- | --- | --- |
| `admin` | ADMIN | – | Tout : supervision, alertes (acquitter, résoudre), démo de pannes, parc et règles **en écriture**, page **Utilisateurs** |
| `operateur` | OPERATEUR | – | Supervision, toutes les alertes avec actions, boutons de démo de panne ; parc et règles en lecture seule |
| `resp.tpub` | RESPONSABLE_FILIALE | TPUB | Espace « Mes écrans » ; alertes d'**écran** |
| `resp.aerolink` | RESPONSABLE_FILIALE | AEROLINK | Espace « Mon réseau » ; alertes de **débit** et **hors ligne** |
| `resp.sphair`, `resp.axgen` | RESPONSABLE_FILIALE | SPH_AIR, AXGEN | Espace « Mon énergie » ; alertes de **batterie** |
| `resp.aneo` | RESPONSABLE_FILIALE | ANEO | Espace « Ma météo » ; alertes de **température** |
| `resp.tdc` | RESPONSABLE_FILIALE | TDC | Espace « Mes données » ; aucune alerte |
| `resp.tpot` | RESPONSABLE_FILIALE | TPOT | Espace « Mes opérations » (chef des opérateurs) ; **toutes** les alertes et interventions, en lecture |
| `technicien` | TECHNICIEN | – | Page d'accueil « Mes interventions » ; supervision en lecture (carte, Porteurs, mesures, raisons de chaque Porteur), **sans la liste des alertes** |
| `direction` | DIRECTION | – | Tableau de bord, espaces de toutes les filiales, statistiques en lecture (carte, indicateurs, alertes) |

Un responsable de filiale arrive sur **son espace** (voir [Espaces filiales](espaces.md)) avec un menu réduit (son
espace, ses rapports, ses interventions) : supervision, gestion du parc, règles et tableau de bord global lui sont
masqués. Pour un realm déjà importé, `infra/keycloak/ajouter-comptes-filiales.sh` ajoute les cinq comptes
`resp.sphair`, `resp.axgen`, `resp.aneo`, `resp.tdc`, `resp.tpot` (idempotent) :
`docker exec -i ps-keycloak bash < infra/keycloak/ajouter-comptes-filiales.sh`.

Administration Keycloak : http://localhost:8180 (compte `KEYCLOAK_ADMIN` du realm *master*, mot de passe
`KEYCLOAK_ADMIN_PASSWORD` de `.env`). Pas d'inscription publique :
les comptes sont créés par un administrateur, depuis la page **Utilisateurs** (voir ci-dessous).

**Droits vérifiés par les services** (Spring Security, rôles lus dans le jeton ; la gateway ne fait que valider le jeton) :

| Ressource | ADMIN | OPERATEUR | RESPONSABLE_FILIALE | TECHNICIEN | DIRECTION |
| --- | --- | --- | --- | --- | --- |
| Supervision : `/api/porteurs`, `/api/statistiques` (GET) | ✓ | ✓ | ✓ | ✓ | ✓ |
| Alertes : `/api/alertes` (GET) et WebSocket `/ws` | toutes | toutes | **sa filiale** | – | toutes |
| Acquitter / résoudre / clôturer une alerte | ✓ | ✓ | – | – | – |
| Démo de pannes : `POST /api/demo/pannes` | ✓ | ✓ | – | – | – |
| Commandes : envoi `POST /api/commandes` | ✓ | ✓ | – | – | – |
| Commandes : historique `GET /api/commandes/**` et WebSocket `/ws/commandes` | ✓ | ✓ | ✓ | ✓ | ✓ |
| Interventions : création, assignation, annulation | ✓ | ✓ | – | – | – |
| Interventions : démarrer, terminer (les siennes) | – | – | – | ✓ | – |
| Interventions : consultation `GET /api/interventions/**` | toutes | toutes | **liées à sa filiale** | **les siennes** | toutes |
| Techniciens assignables `GET /api/utilisateurs/techniciens` | ✓ | ✓ | – | – | – |
| Tableau de bord et exports `GET /api/rapports/indicateurs`, `/export` | tout | – | **sections de sa filiale** | – | tout |
| Espaces filiales `GET /api/rapports/espace`, `/hebdomadaires` | toutes (`?filiale=`) | – | **la sienne** | – | toutes (`?filiale=`) |
| Parc : `GET /api/parc/**` | ✓ | ✓ | ✓ | – | – |
| Parc : ajout, modification, déplacement, maintenance, retrait | ✓ | – | – | – | – |
| Règles : `GET /api/regles` | ✓ | ✓ | ✓ | – | – |
| Règles : création, modification, suppression | ✓ | – | – | – | – |
| Utilisateurs : `/api/utilisateurs/**` | ✓ | – | – | – | – |

Sans jeton : 401 ; jeton valide mais rôle insuffisant : 403. L'interface masque les menus et boutons correspondants
(« Gestion du parc » et « Règles d'alerte » s'affichent en lecture seule sauf pour ADMIN).

**Alertes par filiale** : écran → TPUB ; débit et hors ligne → AEROLINK ; batterie → SPH_AIR et AXGEN ; température →
ANEO ; **toutes** → TPOT (exploitation). TDC n'en reçoit aucune. Consommation et utilisateurs Wi-Fi ne relèvent que de
TPOT (et des profils globaux). Un responsable n'en reçoit pas
d'autres, ni par l'API (`GET /api/alertes/{id}` d'une autre filiale répond 404) ni en temps réel : le WebSocket envoie
chaque alerte à chaque utilisateur connecté qui a le droit de la voir (`/user/queue/alertes`). Les **raisons** d'un
Porteur dans la supervision (`/api/porteurs`, `/api/porteurs/{code}`) suivent la même règle : un responsable ne voit
que celles de sa filiale (la raison « Aucun signal… » d'un Porteur HORS_LIGNE relève d'AEROLINK). Le statut lui-même
(EN_SERVICE, DEGRADE, HORS_LIGNE) reste visible de tous.

**Technicien et alertes (choix assumé)** : le technicien ne gère pas les alertes. Il n'a ni la liste (`/api/alertes`
répond 403), ni le temps réel (`/ws` refusé), ni le compteur ou le panneau d'alertes dans l'interface. En revanche, il
voit **toutes les raisons** d'un Porteur (`/api/porteurs`, panneau de détail), sans filtrage, car il en a besoin pour
diagnostiquer sur site. Ces raisons reprennent les messages des alertes actives : c'est voulu. Ce qui lui est retiré,
c'est la gestion de la liste des alertes (consultation, acquittement, suivi), pas l'information technique sur le Porteur.

## Gestion des comptes (page « Utilisateurs », ADMIN)

- **Créer** un compte : identifiant, prénom, nom, email, rôle, et filiale pour un responsable (obligatoire pour ce rôle,
  ignorée pour les autres). Un **mot de passe temporaire** est généré (14 caractères) et affiché **une seule fois** ;
  Keycloak oblige l'utilisateur à le remplacer à sa première connexion.
- **Changer le rôle** (un seul rôle métier par compte) et la filiale.
- **Désactiver / réactiver** : un compte désactivé ne peut plus se connecter. Pas de suppression (ni dans l'API, ni à
  l'écran) : l'historique reste attribuable.
- **Réinitialiser le mot de passe** : nouveau mot de passe temporaire, affiché une fois, à changer à la connexion.
- Garde-fous : un administrateur ne peut ni désactiver son propre compte ni se retirer le rôle ADMIN (il reste donc
  toujours au moins un administrateur) ; seuls les 5 rôles métier peuvent être attribués.

| Méthode | URL (via la gateway) | Effet |
| --- | --- | --- |
| GET | `/api/utilisateurs` | Comptes (sans les comptes de service) |
| POST | `/api/utilisateurs` | Création (`identifiant`, `prenom`, `nom`, `email`, `role`, `filiale`) → 201 + `motDePasseTemporaire` |
| PUT | `/api/utilisateurs/{id}` | Rôle et filiale (`role`, `filiale`) |
| POST | `/api/utilisateurs/{id}/desactiver` · `/reactiver` | Désactivation / réactivation |
| POST | `/api/utilisateurs/{id}/mot-de-passe-temporaire` | Réinitialisation → `motDePasseTemporaire` |

Erreurs : 400 saisie invalide, 404 compte inconnu, 409 identifiant ou email déjà pris / garde-fou, 502 Keycloak injoignable.

Le service Utilisateurs appelle l'API d'administration de Keycloak avec le client confidentiel `gestion-utilisateurs`
(flux `client_credentials`), dont le compte de service n'a que `manage-users`, `view-users`, `query-users` et `view-realm`
(ni `manage-realm`, ni `manage-clients` : il ne peut pas modifier la configuration du realm). Sur une installation dont
le realm a été importé avant l'ajout de ce client, l'ajouter sans rien effacer :
`docker exec -i ps-keycloak bash < infra/keycloak/ajouter-gestion-utilisateurs.sh` (idempotent ; sous PowerShell :
`Get-Content infra/keycloak/ajouter-gestion-utilisateurs.sh | docker exec -i ps-keycloak bash`).

**Détails techniques**
- Realm importé au premier démarrage depuis `infra/keycloak/realm-tukhnanutha.json` (régénérable avec
  `python infra/keycloak/generer-realm.py`), puis conservé dans le volume `keycloakdata` : `docker compose down -v`
  pour repartir du fichier.
- Jetons vérifiés partout : signature (clés du realm), dates, émetteur `http://localhost:8180/realms/tukhnanutha`
  et audience `supervision-api`. Dans Docker, les clés sont lues sur `http://keycloak:8080` (réseau interne).
- Le frontend renouvelle le jeton avant expiration (5 min) et l'ajoute à chaque appel `/api`. Pour le WebSocket,
  le navigateur ne pouvant pas ajouter d'en-tête, le jeton passe dans l'URL (`/ws?access_token=...`), accepté pour
  `/ws` seulement ; nginx ne journalise pas ces URL. Une connexion WebSocket ouverte reste valide jusqu'à sa fermeture.
- Le simulateur obtient un jeton par le flux `client_credentials` (client `simulateur`, rôle technique `SIMULATEUR` :
  lecture du parc et création du jeu de données initial seulement).
  **Diagnostic : « Porteurs tous hors ligne » après une migration.** Si le journal du simulateur répète
  `Service Parc injoignable (403 …) - jeton refusé`, le compte de service `service-account-simulateur` a perdu ses rôles
  `SIMULATEUR` et `IDENTIFIANTS_MQTT` (le jeton est valide mais ne porte aucun rôle métier) : le simulateur ne connaît alors aucun Porteur et
  n'émet rien, alors que Mosquitto et telemetry-service sont sains. Les rétablir (idempotent) :
  `docker exec -i ps-keycloak bash < infra/keycloak/activer-identifiants-mqtt.sh` avec les variables du `.env`, ou
  `kcadm.sh add-roles -r tukhnanutha --uusername service-account-simulateur --rolename SIMULATEUR --rolename IDENTIFIANTS_MQTT`.
  `infra/keycloak/mettre-a-jour-secrets.sh` les vérifie désormais à chaque passage.
  **Même famille de panne : page Utilisateurs sur « Chargement… »** et, à la création, « Keycloak a refusé l'opération : le
  compte de service … n'a pas les droits requis ». Le jeton de `service-account-gestion-utilisateurs` est valide (secret
  identique des deux côtés) mais ne porte plus les rôles `manage-users`, `view-users`, `query-users`, `view-realm` du client
  `realm-management` : Keycloak répond 403 à l'API d'administration. **Cause racine** (reproduite sur Keycloak 25.0.6) :
  `kcadm update clients/ID -f '{"secret":…}'` *remplace* la représentation du client, désactive son compte de service, que
  Keycloak supprime avec ses rôles ; il est recréé au jeton suivant, vide de rôles. `mettre-a-jour-secrets.sh` envoie
  maintenant un corps complet (confidentiel, compte de service, aucun flux interactif) puis réaffirme les rôles des deux
  comptes de service après les mises à jour. Rétablir à la main :
  `kcadm.sh add-roles -r tukhnanutha --uusername service-account-gestion-utilisateurs --cclientid realm-management --rolename manage-users --rolename view-users --rolename query-users --rolename view-realm`.
  **Détection** : user-service lit les rôles de son propre jeton au démarrage (journal ERROR qui nomme les rôles manquants) et
  dans `/actuator/health` (composant `annuaire`, DOWN avec la cause, résultat gardé 60 s) ; un 403 de Keycloak est expliqué à
  l'utilisateur et fait oublier le jeton en cache, de sorte qu'une réparation est prise en compte tout de suite.
  **Test de régression** (Docker requis, Keycloak jetable avec le realm du dépôt, aucune donnée réelle) :
  `bash infra/keycloak/test-conservation-roles.sh`.
- **Secrets hors du dépôt.** Aucun secret n'est versionné : `.env` (ignoré par Git) contient les mots de passe MQTT,
  la clé AES des secrets MQTT, les secrets des clients Keycloak `simulateur` et `gestion-utilisateurs`, le mot de
  passe de l'administrateur Keycloak et celui de PostgreSQL. `./infra/mosquitto/generer-secrets.ps1` crée `.env` ou
  y ajoute seulement les variables manquantes, sans toucher aux valeurs existantes ni les afficher ;
  `.env.example` liste les variables. Compose refuse de démarrer si l'une manque. Un test
  (`python -m pytest infra`) parcourt les fichiers suivis par Git et échoue si l'un des anciens secrets en clair
  réapparaît.
- **Seuls les comptes de démonstration** (mot de passe `demo`, listés plus haut) restent dans le realm importé :
  ils servent à la soutenance et doivent être supprimés ou changés hors démonstration, tout comme le mode
  `start-dev` de Keycloak (HTTP, base H2).
- **Installation déjà en place** (volumes `pgdata` et `keycloakdata` conservés). Les variables `POSTGRES_PASSWORD`,
  `KEYCLOAK_ADMIN_PASSWORD` et les secrets de clients ne sont lues qu'à la création des volumes. Pour les appliquer
  sans effacer de données :

  ```powershell
  ./infra/mosquitto/generer-secrets.ps1                    # ajoute les variables manquantes à .env
  ./infra/appliquer-secrets.ps1 -AncienMotDePasseKeycloak <ancien mot de passe administrateur>
  docker compose up -d --build                             # les conteneurs relisent .env
  ```

  `appliquer-secrets.ps1` change le mot de passe PostgreSQL (`infra/postgres/changer-mot-de-passe.sh`), puis celui
  de l'administrateur Keycloak et les secrets des clients `simulateur` et `gestion-utilisateurs`
  (`infra/keycloak/mettre-a-jour-secrets.sh`, idempotent). Les valeurs transitent par un fichier temporaire supprimé
  à la fin, jamais par la ligne de commande ni par les journaux. Les scripts qui écrivent du JSON échappent les
  valeurs (guillemets, barres obliques inverses) et refusent les retours à la ligne ; ceci est testé.
- Le secret du service Utilisateurs est `GESTION_UTILISATEURS_CLIENT_SECRET` ; sans lui le service répond par une erreur
  explicite plutôt que de contacter Keycloak. Le mot de passe PostgreSQL des services Spring vient de
  `POSTGRES_PASSWORD` (à charger dans le terminal en mode développement, voir [mqtt.md](mqtt.md)).

## Identités MQTT des Porteurs

Voir [Sécurité MQTT](mqtt.md) pour les comptes par Porteur, les ACL, les secrets injectés, l’accès interne réservé au simulateur et la migration des installations existantes.
