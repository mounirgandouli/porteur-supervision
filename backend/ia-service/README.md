# ia-service — IA prédictive (BF8)

Service Python 3.12 (FastAPI, scikit-learn, pandas), port 8088, routé par la gateway sous `/api/ia/**`.
Il est sécurisé par les jetons Keycloak, avec le même émetteur et la même audience que les services Spring.

## Données

Le service lit quatre topics Kafka :

- `parc` : statuts du registre. Aucune prédiction n'est faite pour un Porteur EN_MAINTENANCE ou RETIRE.
- `mesures` : historique glissant par Porteur.
- `alertes` : alertes des règles des dernières 24 h simulées. Les alertes préventives ne sont pas comptées.
- `pannes` : début et fin des pannes, publiés par le simulateur. Ce sont les étiquettes de l'entraînement supervisé.

Au premier démarrage, un jeu d'amorçage synthétique (`ia/synthese.py`, même physique que le simulateur) sert à
entraîner les modèles. Les mesures collectées pendant le fonctionnement du simulateur s'y ajoutent au
réentraînement et sont évaluées séparément. Elles ne constituent pas des données de terrain provenant de Porteurs réels.

## Modèles (`ia/modeles.py`)

| Modèle | Algorithme | Sortie | Évaluation |
|---|---|---|---|
| Anomalies | Isolation Forest (écarts à la normale du type, jour ou nuit, et heure simulée) | anomalie + métrique la plus en cause | précision, rappel, F1 |
| Autonomie | Gradient Boosting (référence : régression linéaire) | heures avant de passer sous 20 % | MAE (h) |
| Risque | Random Forest | probabilité de panne dans l'heure, de 0 à 100 | précision, rappel, F1 |

L'évaluation est faite séparément pour chaque origine (jeu synthétique et simulation en fonctionnement), selon deux
protocoles : période future tenue à l'écart avec embargo de 24 h simulées, et Porteurs entièrement exclus de
l'apprentissage. Les fenêtres dont l'issue future n'est pas observable (fin d'historique ou silence supérieur à une
heure simulée) ne sont pas étiquetées négatives. Si les volumes ou les classes sont insuffisants, l'interface indique
pourquoi l'évaluation est indisponible. Les scores du jeu d'ajustement final ne sont pas présentés comme des scores
de validation. Chaque évaluation expose aussi les périodes, Porteurs, volumes et nombres d'issues observables.

Chaque prédiction est expliquée en français (`ia/explications.py`) et publiée sur le topic `predictions` avec l'instant
de mesure, l'instant de calcul, son expiration et son état de fraîcheur. Une prédiction fondée sur une mesure périmée
reste consultable comme historique, mais n'est pas publiée pour déclencher une alerte préventive. Côté alert-service, une
prédiction périmée n'ouvre ni n'entretient d'alerte (journal debug), mais une prédiction « normale » reçue en retard peut
encore résoudre l'alerte déjà ouverte ; un écart d'horloge de 5 s entre services est toléré. Le délai est réglable avec
`IA_VALIDITE_PREDICTION_S` (60 secondes par défaut), variable unique lue par ia-, alert- et reporting-service (`.env`).

Le plancher `IA_LIGNES_REELLES_MIN` (300 par défaut) fixe le nombre de lignes de simulation en fonctionnement nécessaire
pour les mêler à l'amorçage ; en dessous, l'entraînement se fait sur l'amorçage seul et l'évaluation réelle est
« indisponible ». Le rappel du risque est détaillé par type de panne (`metriques.risque.par_type_panne`). Un second
entraînement lancé pendant qu'un autre tourne est refusé (`409`). L'évaluation hors ligne se lance avec
`python scripts/verifier_evaluations.py`.

Les recommandations de maintenance réutilisent les seuils de l'alerte préventive (`ia/domaine.py` : risque 70,
autonomie 3 h, à garder alignés avec alert-service `ReglePreventive`) ; un niveau MOYEN (risque > 40, autonomie < 6 h)
signifie « inspecter sans alerte » et le dit dans ses facteurs. Une valeur absente n'est jamais remplacée par une valeur
rassurante.

Le réentraînement se fait toutes les `IA_PERIODE_ENTRAINEMENT_MIN` minutes (30 par défaut), ou avec le bouton
« Réentraîner » de la page « IA ». Les métriques et les modèles sont stockés dans le schéma `ia`.

## API

| Méthode et chemin | Rôles |
|---|---|
| `GET /api/ia/modeles` | ADMIN |
| `POST /api/ia/modeles/entrainement` | ADMIN |
| `GET /api/ia/risques?limite=20` | ADMIN, OPERATEUR, DIRECTION |
| `GET /api/ia/porteurs/{code}` | ADMIN, OPERATEUR, DIRECTION, TECHNICIEN |

## Lancer

```bash
pip install -r requirements-test.txt && python -m pytest
# POSTGRES_PASSWORD (de .env) doit être défini ; ou IA_BASE_URL=postgresql+psycopg2://supervision:<mot de passe>@localhost:5432/supervision
python -m ia.main
```

Variables d'environnement :

- `SPRING_KAFKA_BOOTSTRAP_SERVERS` : adresse de Kafka.
- `IA_KAFKA_ENABLED` : active ou non la lecture de Kafka.
- `IA_HISTORIQUE_H` : heures réelles relues au démarrage (3 par défaut).
- `IA_PERIODE_ENTRAINEMENT_MIN` : période du réentraînement automatique, en minutes.
- `IA_LIGNES_REELLES_MIN` : plancher de lignes réelles pour l'entraînement mixte (300 par défaut).
- `IA_VALIDITE_PREDICTION_S` : durée maximale de validité d'une prédiction depuis sa mesure, en secondes (60 par défaut).
- `SECURITE_JWK_SET_URI`, `SECURITE_ISSUER`, `SECURITE_AUDIENCE` : vérification des jetons Keycloak.
