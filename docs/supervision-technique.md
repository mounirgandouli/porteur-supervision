# Supervision technique (Prometheus et Grafana)

Cette page décrit la supervision **de la plateforme elle-même** (santé des services, Kafka, indicateurs métier), à ne pas
confondre avec la supervision **des Porteurs** (application web, alertes, incidents).

## Architecture

```
services Spring --/actuator/prometheus (port de gestion = port du service + 1000, réseau Docker interne)--> Prometheus :9090 (non publié)
ia-service ------/metrics (port 8088, jamais routé par la gateway)-------------------------------------> Prometheus
Prometheus <--source de données provisionnée-- Grafana :3000 (publié)  <-- lien « Supervision technique » (ADMIN) du frontend
```

- **Ports de gestion** : gateway 9080, telemetry 9081, alert 9082, parc 9083, user 9084, commande 9085, intervention 9086,
  reporting 9087, incident 9089, campagne 9091 (variable `MANAGEMENT_PORT` pour en changer). Ils ne sont **pas publiés**
  par Docker et la gateway ne route rien hors de `/api` et `/ws` : les métriques ne sont donc jamais joignables de
  l'extérieur. Conséquence : `/actuator/health` n'est plus servi sur le port applicatif (il l'est sur le port de gestion).
- **Métriques métier** (sans donnée personnelle ni identifiant de Porteur, seulement des comptes par catégorie) :
  `supervision_mesures_recues_total` (telemetry), `supervision_alertes_ouvertes{severite}` (alert),
  `supervision_commandes{statut}` (commande), `supervision_incidents_ouverts{priorite}` (incident). Les compteurs lus en
  base sont mis en cache 5 s.
- **Rétention** Prometheus : 7 jours (volume `porteur-supervision_prometheusdata`) ; base Grafana : volume `grafanadata`.

## Accès

- Grafana : <http://localhost:3000>, compte `admin`, mot de passe `GRAFANA_ADMIN_PASSWORD` du fichier `.env` (privé,
  généré par `infra/mosquitto/generer-secrets.ps1`). L'accès anonyme et l'inscription sont désactivés.
- Frontend : le menu « Supervision technique » n'apparaît que pour ADMIN ; il ouvre Grafana dans un nouvel onglet
  (Grafana demande son propre mot de passe : le menu n'est pas une protection, seul le mot de passe en est une).
- Prometheus n'est pas publié ; pour l'interroger : `docker exec ps-prometheus wget -qO- 'http://localhost:9090/api/v1/targets'`.

## Tableaux de bord (dossier `infra/grafana/dashboards`, provisionnés, non modifiables depuis l'interface)

1. **Santé des services** : cibles UP/DOWN, mémoire, CPU, requêtes HTTP, erreurs 5xx, latence, connexions base.
2. **Kafka et mesures** : mesures MQTT acceptées par seconde, messages consommés/publiés, retard des consommateurs.
3. **Indicateurs métier** : alertes actives par sévérité, incidents ouverts par priorité, commandes par statut.

## Mise en route sur une installation existante

```bash
# ajouter GRAFANA_ADMIN_PASSWORD à .env sans toucher aux autres valeurs (PowerShell)
./infra/mosquitto/generer-secrets.ps1
# reconstruire UN service à la fois (les métriques sont dans les images), puis :
docker compose up -d prometheus grafana
```

Sans reconstruction, les services déjà lancés n'exposent pas encore de métriques : leurs cibles sont DOWN dans Prometheus.

## Retour en arrière

Le tag git `avant-grafana` marque le dernier commit sans supervision technique :
`git checkout avant-grafana` puis `docker compose up -d --build` (les volumes ne sont pas touchés).
