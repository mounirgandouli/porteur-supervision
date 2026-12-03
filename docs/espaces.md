# Espaces filiales

Chaque responsable de filiale (rôle RESPONSABLE_FILIALE, attribut `filiale` du compte) arrive sur **son espace**,
pensé pour son métier, au lieu de la supervision complète du parc. Le menu est réduit à trois entrées : son espace,
**Mes rapports** et **Interventions**. La supervision, la gestion du parc, les règles d'alerte et le tableau de bord
global lui sont masqués (une adresse tapée à la main le ramène à son espace). ADMIN et DIRECTION ouvrent n'importe quel
espace par le menu **Espaces filiales** (choix de la filiale en haut de page).

| Filiale | Espace | Chiffres clés | Rapport |
| --- | --- | --- | --- |
| TPUB | Mes écrans | écrans allumés / total, temps d'écran allumé, personnes autour des écrans, écrans en mode économie | disponibilité des écrans, temps éteint par Porteur, audience par ville et par heure (simulée), incidents d'écran |
| AEROLINK | Mon réseau | Porteurs connectés / total, temps connecté, débit moyen, utilisateurs Wi-Fi | disponibilité réseau, coupures et leur durée, débit moyen par ville, pics d'utilisateurs |
| SPH_AIR, AXGEN | Mon énergie | batterie moyenne, Porteurs en batterie faible, bilan énergétique, autonomie moyenne | énergie produite et consommée par ville, alertes batterie, Porteurs les plus gourmands, recommandation |
| ANEO | Ma météo | capteurs actifs, température, humidité et vent moyens | relevés par ville, capteurs en panne, jours extrêmes (plus chaud, plus froid, plus venteux) |
| TDC | Mes données | données reçues (reçues ÷ attendues), Porteurs complets, trous de données, Porteurs sans données | complétude par Porteur et par ville, trous de télémétrie |
| TPOT | Mes opérations | alertes en attente depuis plus de 15 min, délai moyen de prise en charge, délai moyen de résolution, commandes réussies | toutes les alertes, interventions par technicien et ouvertes, commandes par type |

TPOT est la filiale d'exploitation (les opérateurs) : son responsable est le chef des opérateurs et voit **toutes** les
alertes et toutes les interventions, en lecture. ANEO reçoit les alertes de **température** ; TDC n'a pas d'alertes, son
espace montre les trous de données à la place.

## Ce que montre un espace

1. **En bref** : 2 à 4 phrases générées, sans jargon, puis un conseil. Exemple (TPUB) : « 25 écrans sur 26 fonctionnent.
   TN-BIZ-003 (Bizerte) est éteint depuis 10 min, une intervention est planifiée. »
2. **Chiffres clés** : valeur, flèche (▲ ▼ =) comparée à la **période précédente de même durée**, verte si l'évolution
   va dans le bon sens, rouge sinon, grise si le sens est neutre (température) ; objectif (atteint ✓ / non atteint ✗).
   Les chiffres « n sur total » décrivent l'état actuel et n'ont pas de comparaison.
3. **Carte** limitée aux Porteurs suivis par l'espace (en service ou en maintenance), coloriés selon le métier
   (vert : tout va bien, jaune : à surveiller, rouge : problème, gris : inactif ou en maintenance).
4. **Vos Porteurs** : tableau aux colonnes du métier (écran et contenu affiché, débit, batterie et autonomie…).
5. **Alertes** (temps réel, celles de la filiale) et **interventions qui la concernent** (ouvertes d'abord).
6. **Graphiques**, **incidents de la période** (alertes, coupures, trous de données) racontés simplement.
7. **Détails** repliables : tableaux complets et éléments techniques (méthode de calcul, seuils).

La page se rafraîchit chaque minute. Périodes : aujourd'hui, 7 jours (par défaut), 30 jours.

## Objectifs et seuils (`rapports.*` dans `application.yml` du service Rapports)

| Paramètre | Défaut | Utilisé par |
| --- | --- | --- |
| `objectifs.disponibilite-ecrans-pct` | 98 | écrans allumés, temps d'écran allumé |
| `objectifs.porteurs-connectes-pct` / `debit-moyen-mbps` | 98 / 20 | Mon réseau |
| `objectifs.batterie-moyenne-pct` / `bilan-kwh` | 50 / 0 | Mon énergie |
| `objectifs.capteurs-actifs-pct` | 100 | Ma météo |
| `objectifs.donnees-recues-pct` | 95 | Mes données |
| `objectifs.acquittement-min` / `reussite-commandes-pct` | 15 / 90 | Mes opérations |
| `seuils.batterie-faible-pct` / `debit-faible-mbps` | 20 / 5 | batterie faible, débit faible |
| `intervalle-attendu` | 5s | mesures attendues (TDC) |
| `capacites-batterie-wh` | A 3000, B 2600, C 2000, D 1200 | autonomie = capacité × charge ÷ consommation |

Règles : un Porteur est « sans nouvelles » s'il est HORS_LIGNE ou silencieux depuis plus de 2 min ; « données
attendues » = temps en service au parc (maintenance exclue) ÷ 5 s ; un **trou de données** = une heure (au moins à moitié
en service) reçue à moins de 50 %, les heures consécutives étant regroupées ; une alerte **non traitée** = OUVERTE
(pas acquittée) depuis plus de 15 min.

## Rapports

- **À la demande** (bouton Rapport de l'espace, ou page *Mes rapports* avec une période personnalisée ≤ 90 jours) :
  - PDF : synthèse rédigée et conseil, chiffres clés comparés (cases vertes ou rouges selon l'objectif), graphiques,
    Porteurs, incidents, détails ;
  - Excel : feuilles « Synthèse », « Porteurs », « Incidents », puis une feuille par graphique et par détail.
- **Hebdomadaire** : chaque lundi à 6 h (Africa/Tunis), pour la semaine précédente (lundi → dimanche) et pour chaque
  filiale, PDF et Excel stockés dans la table `rapport_hebdo`. Un rattrapage tourne toutes les heures (le premier 10 min
  après le démarrage, le temps de relire Kafka) et génère une semaine manquante (service arrêté le lundi) ; il est
  idempotent (unicité filiale + semaine). Désactivable par `rapports.hebdomadaires.auto=false`.

## API (via la gateway, rôles ADMIN, DIRECTION, RESPONSABLE_FILIALE)

| Méthode | URL | Effet |
| --- | --- | --- |
| GET | `/api/rapports/espace?periode=&debut=&fin=&filiale=` | Contenu de l'espace (JSON) |
| GET | `/api/rapports/espace/export?format=pdf\|xlsx&periode=…` | Rapport à la demande (`rapport-<filiale>-<date>.pdf\|xlsx`) |
| GET | `/api/rapports/hebdomadaires?filiale=` | Historique des rapports hebdomadaires (sans les fichiers) |
| GET | `/api/rapports/hebdomadaires/{id}?format=pdf\|xlsx` | Un rapport hebdomadaire |

Un responsable reçoit **toujours** sa propre filiale : le paramètre `filiale` est ignoré, et le rapport hebdomadaire
d'une autre filiale répond 404. ADMIN et DIRECTION doivent donner `filiale` (400 sinon). OPERATEUR et TECHNICIEN : 403 ;
responsable sans filiale (ou filiale inconnue) : 403.

## Mise en œuvre

`reporting-service/domaine/espaces/` (sans Spring) : `Contexte` (tout ce qui est lu en base), un constructeur par espace
(`EspaceEcrans`, `EspaceReseau`, `EspaceEnergie`, `EspaceMeteo`, `EspaceDonnees`, `EspaceOperations`), `Redaction`
(phrases, nombres, durées, tendances) et un modèle générique `ModeleEspace.EspaceDto` que l'écran
(`frontend/src/app/features/espace`) et les exports (`export/EspacePdf`, `export/EspaceExcel`) mettent en forme sans
connaître le métier. L'état courant de chaque Porteur (dernière mesure, statut, depuis quand un écran est éteint, un
Porteur hors ligne ou en batterie faible) est tenu dans `porteur_rapport` ; les relevés horaires (débit, batterie,
météo, écran éteint, mode économie, pic d'utilisateurs) dans `agregat_horaire`.
