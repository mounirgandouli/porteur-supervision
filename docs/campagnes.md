# Campagnes d'affichage TPUB (BF12)

Une **campagne** diffuse le visuel d'un **annonceur** sur des écrans de Porteurs (types A, B, C) pendant des créneaux
horaires quotidiens, entre deux dates. Le service Campagnes (`campagne-service`, port interne 8091, schéma `campagnes`,
Flyway) planifie, commande les écrans par commande-service, **prouve** la diffusion avec la télémétrie et la restitue à
l'annonceur (rapport PDF). Décisions de conception : [PLAN-CAMPAGNES](PLAN-CAMPAGNES.md). Contrats : [api](api.md) et
[messages](messages.md). Parcours de recette : [RECETTE-MANUELLE](RECETTE-MANUELLE.md), test 17.

## Règles

| Sujet | Règle |
| --- | --- |
| Statuts | Brouillon → Planifiée → En cours → Terminée ; Suspendue (reprise possible) ; une campagne planifiée peut repasser en brouillon. Les passages Planifiée → En cours → Terminée suivent les dates (automatique). |
| Heure des créneaux | Les créneaux suivent l'**heure de diffusion** : l'heure simulée (`heureSimulee` de la télémétrie) avec le simulateur, l'heure réelle sinon (`campagnes.source-heure`). Les dates restent réelles (fuseau `Africa/Tunis`). |
| Ciblage | Union de villes, types (A, B, C) et codes de Porteurs. À la **validation**, la liste des écrans est résolue une fois et **figée** ; un Porteur ajouté ensuite n'y entre pas sans repasser par le brouillon. |
| Conflits | Deux campagnes ne peuvent pas occuper le même écran au même créneau. La validation est **refusée** (409) et liste les écrans, créneaux et campagnes en cause (bouton « Vérifier les conflits »). |
| Visuel | PNG ou JPEG, 5 Mo au plus, de 640 × 360 à 4096 × 4096 pixels ; contrôlé (signature, dimensions), ré-encodé, jamais interprété. SVG, faux PNG et doubles extensions sont refusés (400). Stocké dans le volume `campagnesdata`. |
| Diffusion | Réconciliation périodique entre l'état voulu et l'état observé : au début d'un créneau, commande `CHANGER_CONTENU_ECRAN` vers chaque écran ; à la fin, retour au contenu par défaut. Un écran RETIRE, en maintenance ou hors ligne n'est pas commandé. Les commandes figurent dans l'historique de commande-service (auteur `service-account-campagne-service`). Le début d'un créneau est **anticipé** de la latence de bout en bout (`campagnes.diffusion.anticipation`, 8 s réelles par défaut, soit 38 min simulées à 288× ; mesurée entre 7 et 10 s) : la commande part avant le créneau pour que le contenu soit affiché à l'heure, à la résolution des mesures près (5 s réelles). La fin n'est pas anticipée. Choix : compter le prévu à partir de la première commande acceptée aurait caché le retard dans le taux ; l'anticipation le supprime à la source. |
| Registre des écrans | Le topic `parc` est **compacté** (une fiche par Porteur, jamais effacée par la rétention) et parc-service en republie toutes les fiches à chaque démarrage : le service relit donc le registre complet (29 Porteurs). En filet de sécurité, un Porteur qui émet des mesures sans figurer au registre (démarrage avant la republication) y est ajouté avec le type, la ville et le **statut administratif porté par la mesure** (`statutParc`) ; sans ce statut (ancien message), rien n'est supposé. Le topic `statuts` ne convient pas : il ne porte que le statut technique (EN_SERVICE, DEGRADE, HORS_LIGNE), pas la maintenance. Un événement « parc » remplace toujours l'entrée, et une mesure ne modifie jamais un Porteur déjà connu. |
| Preuve | La diffusion est établie par la **télémétrie** (`contenuEcran` affiché, `ecranActif`), pas par l'envoi de la commande : temps prévu, temps diffusé, taux, audience estimée (utilisateurs Wi-Fi), interruptions avec cause et durée. |
| Interruptions | Causes : Porteur hors ligne, écran éteint, panne d'écran, maintenance ou Porteur hors service, contenu pas (ou plus) affiché. |
| Lien BF11 | Une extinction d'écran (`ECRAN_ETEINT`, `PANNE`) pendant une campagne en cours est publiée sur le topic `campagnes` : incident-service relève l'incident du Porteur à **Haute** au moins, ou en ouvre un, avec la mention de la campagne. Les autres causes restent comptées en non-diffusé. |
| Rapport annonceur | PDF généré à la demande : chiffres clés, heures par ville et par écran, audience estimée, interruptions, traçabilité des commandes. Pas d'Excel, pas d'e-mail. |

## Rôles

| Action | ADMIN | Resp. TPUB | OPERATEUR | DIRECTION | Autres resp. | TECHNICIEN |
| --- | --- | --- | --- | --- | --- | --- |
| Créer, modifier, valider, suspendre | Oui | Oui | 403 | 403 | 403 | 403 |
| Lire annonceurs, campagnes, résultats, PDF | Oui | Oui | Oui | Oui | 403 | 403 |

Le responsable est reconnu par la revendication `filiale` = `TPUB`. Le service entier est interdit aux autres : réponse 403
et pas de menu « Campagnes » (pas de 404, ce n'est pas une ressource hors périmètre).

## Interface

Menu **Campagnes** : liste filtrable (statut, annonceur, ville), **Nouvelle campagne**, **Annonceurs**. La fiche d'une
campagne contient le formulaire (créneaux, ciblage, visuel avec aperçu), la liste des écrans, **Vérifier les conflits**,
les actions (**Valider la campagne**, **Suspendre**, **Reprendre**, **Repasser en brouillon**, **Prolonger la campagne**,
**Supprimer le brouillon**) et, une fois diffusée, **Résultats de diffusion** avec **Télécharger le rapport PDF**.

## Exploitation

- **Nouvelle pile** : `docker compose up --build -d` ; renseigner `CAMPAGNES_CLIENT_SECRET` dans `.env` (voir `.env.example`).
- **Realm Keycloak déjà importé** : `infra/keycloak/activer-campagnes.sh` (idempotent) crée le client confidentiel
  `campagne-service` (client_credentials, rôle technique `DIFFUSION_CAMPAGNES`) ; aucun volume à supprimer.
- Dans commande-service, ce rôle n'autorise que `POST /api/commandes` de type `CHANGER_CONTENU_ECRAN` (avec `azp=campagne-service`).
- Le conteneur `ps-campagnes` n'est pas publié ; la passerelle route `/api/annonceurs/**` et `/api/campagnes/**`
  (`SERVICES_CAMPAGNES_URL`). nginx autorise le téléversement d'un visuel (`client_max_body_size`) par `location /api/campagnes` **sans barre finale** : avec `/api/campagnes/`, nginx redirige `/api/campagnes` (liste, création) vers `http://localhost/api/campagnes/` sans le port 4200 et le navigateur affiche « Service injoignable ». `npm test` vérifie ce point (`frontend/scripts/verifier-nginx.mjs`).
- Sauvegarder le volume `campagnesdata` avec la base (les visuels ne sont pas en base).
- Tests : `cd backend && mvn -pl campagne-service test` ; Postgres réel avec `POSTGRES_TEST_URL/USER/PASSWORD`
  (`MigrationsFlywayTest`, `SchemaMigreValideParHibernateTest`) ; `cd frontend && npm test`.

## Hors périmètre de la version 1

Plusieurs instances (verrou et horloge en mémoire), outbox atomique, tarification et facturation, envoi du rapport par
e-mail, export Excel, vidéo ou WebP, priorités entre annonceurs, extinction horaire programmée des écrans (le simulateur
n'en a pas : toute extinction en campagne est une interruption), matériel réel (URL signée de téléchargement du visuel).
Les campagnes ne sont pas ingérées par reporting-service (pas de section dans le Tableau de bord ni dans les espaces).
