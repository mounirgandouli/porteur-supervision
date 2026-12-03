# Rapports et tableau de bord de la Direction (BF10)

Page **Tableau de bord** (http://localhost:4200/tableau-de-bord) : indicateurs du parc sur une période, filtrables par
ville et par type de Porteur, avec graphiques et exports **PDF** et **Excel**. Pour un compte DIRECTION, c'est la page
d'accueil après connexion (la supervision reste accessible par le menu, sur `/supervision`).

## Données

Le service **Rapports** (`backend/reporting-service`, port 8087) ne lit aucune base des autres services : il consomme
les topics Kafka et tient ses propres tables d'agrégats (schéma `rapports` de la base `supervision`).

| Topic | Ce qui est gardé |
| --- | --- |
| `parc` | Registre des Porteurs (ville, type) et changements de statut parc (maintenance, retrait…) |
| `mesures` | **Agrégats horaires** par Porteur, jamais chaque mesure : énergie solaire, éolienne et consommée (Wh), utilisateurs Wi-Fi, mesures écran allumé ; plus l'audience par jour et **heure simulée** de la journée. La ville et le type viennent aussi de ce topic (le topic `parc` ne contient pas l'historique des Porteurs les plus anciens) |
| `statuts` | Changements de statut technique (EN_SERVICE, DEGRADE, HORS_LIGNE) |
| `alertes`, `commandes`, `interventions` | Dernier état connu de chaque alerte, commande et intervention |

Le topic `alertes` contient deux formats : l'enveloppe actuelle `{"type", "alerte"}` et, au début de l'historique,
l'alerte seule (premières versions du service Alertes) ; les deux sont lus.

Au premier démarrage, tout l'historique gardé par Kafka (7 jours) est relu ; ensuite chaque message est traité une
fois (offsets validés, un groupe de consommateurs par topic). Les écouteurs tournent en parallèle : si deux topics
créent le même Porteur au même instant, la transaction perdante est annulée puis rejouée (sans double comptage). Les changements d'état et les dernières versions sont
idempotents : rejouer un topic ne fausse rien. Un message arrivé en retard ne fait pas reculer une alerte, une commande
ou une intervention.

## Indicateurs

| Section | Indicateurs | Définition |
| --- | --- | --- |
| Disponibilité | % EN_SERVICE, % dégradé | Temps au statut technique EN_SERVICE ÷ temps où le Porteur est **en service au parc** (maintenance, planification, retrait exclus). Avant son premier changement de statut, un Porteur est dans son « ancien statut » ; sans changement, il est EN_SERVICE depuis sa première mesure |
| Disponibilité réseau | % hors HORS_LIGNE | Même temps compté, sans être HORS_LIGNE |
| Disponibilité des écrans | % écran allumé | Mesures avec l'écran allumé ÷ mesures des Porteurs à écran (types A, B, C) |
| Énergie | Production solaire, éolienne, consommation, bilan (kWh) | Σ puissance × durée depuis la mesure précédente du Porteur (5 s si inconnue, 60 s au plus) |
| Alertes | Nombre par sévérité et par filiale, délais moyens d'acquittement et de résolution (min) | Alertes **ouvertes** sur la période. Une alerte batterie compte pour SPH_AIR et pour AXGEN |
| Commandes | Taux de réussite par type | EXECUTEE ÷ commandes terminées (EXECUTEE, ECHOUEE, EXPIREE) créées sur la période |
| Interventions | Nombre par statut, délai moyen de résolution (h), par technicien | Délai = création → fin, pour les interventions TERMINEE créées sur la période |
| Audience | Utilisateurs Wi-Fi simultanés par ville et par heure de la journée | Somme des moyennes de chaque Porteur ; l'heure est l'**heure simulée** (le profil jour/nuit reste visible à ×288) |

Graphiques d'évolution : une tranche par heure pour « Aujourd'hui », par jour sinon (jours comptés à l'heure de Tunis).

## Périodes et filtres

- `AUJOURDHUI` (depuis minuit, heure de Tunis), `SEPT_JOURS`, `TRENTE_JOURS` (glissants, jusqu'à maintenant),
  `PERSONNALISEE` (dates de début et de fin incluses, 90 jours au plus).
- Ville et type : facultatifs ; les listes proposées sont celles des Porteurs connus du service.

## Qui voit quoi

| Profil | Sections |
| --- | --- |
| ADMIN, DIRECTION | Toutes |
| RESPONSABLE_FILIALE TPUB | Alertes écran, disponibilité des écrans, audience Wi-Fi (estimation de l'exposition publicitaire) |
| RESPONSABLE_FILIALE AEROLINK | Alertes réseau (débit, hors ligne), disponibilité réseau, audience Wi-Fi |
| RESPONSABLE_FILIALE SPH_AIR, AXGEN | Alertes batterie, énergie |
| OPERATEUR, TECHNICIEN | Pas d'accès (403) |

Chaque responsable voit aussi les **interventions liées à ses alertes**. Les autres sections ne sont ni calculées ni
envoyées, ni à l'écran, ni dans les exports. ANEO voit ses alertes de température, TPOT les alertes, commandes et
interventions de tout le parc, TDC aucune section.

Dans l'interface, le tableau de bord global n'est proposé qu'à ADMIN et DIRECTION : un responsable a son **espace
filiale** et ses rapports (voir [Espaces filiales](espaces.md)), l'API ci-dessous restant ouverte à son périmètre.

## API (via la gateway)

| Méthode | URL | Effet |
| --- | --- | --- |
| GET | `/api/rapports/indicateurs?periode=&debut=&fin=&ville=&type=` | Indicateurs (JSON) ; une section hors périmètre est absente |
| GET | `/api/rapports/export?format=pdf\|xlsx&periode=…` | Rapport en pièce jointe (`rapport-<période>-<date>.pdf\|xlsx`) |

Erreurs : 400 période ou format invalide (ex. période personnalisée sans dates), 401 sans jeton, 403 pour un rôle sans accès.

## Exports

Générés par le serveur, avec le même périmètre que l'écran :
- **PDF** (OpenPDF) : titre, période, filtres, périmètre, date de génération, puis pour chaque section ses KPI en tableau
  et ses graphiques (JFreeChart) : évolution de la disponibilité et de l'énergie, disponibilité par ville, alertes par
  sévérité et dans le temps, audience par ville et par heure.
- **Excel** (Apache POI) : une feuille « Synthèse », puis une feuille par indicateur (Disponibilité, Énergie, Alertes,
  Commandes, Interventions, Audience) avec des valeurs numériques exploitables.

## Limites (v0.1)

- Les mesures s'additionnent : si le service s'arrête brutalement au milieu d'un lot, ce lot peut être compté deux fois
  à la reprise (les offsets sont validés après le lot). Les autres topics sont idempotents.
- Si la base des rapports est vidée alors que les offsets Kafka sont conservés, l'historique n'est pas reconstruit :
  supprimer aussi les groupes `rapports-*` (Kafka UI) pour tout relire.
- L'historique est limité à la rétention de Kafka (7 jours) au premier démarrage du service.
