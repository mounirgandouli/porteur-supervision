# Audit : liste finale « avant la soutenance »

Audit fait en lecture seule à partir de `docs/cahier-des-charges.md`, du code et du README. Les tests n'ont pas été relancés.
Priorité = valeur pour le jury, risque de question piège et effort. Efforts : S (≤ 1 jour), M (2–3 jours), L (≥ 4 jours).

**Socle conseillé si le temps manque : points 1 à 7 et 13.** Ensuite 8, 9 et 10. Les points 11, 14 et 15 sont à faire ou à annoncer comme perspectives dans le rapport.

| # | Point | Effort |
|---|---|---|
| 1 | Aligner le cahier des charges sur la réalité | S |
| 2 | Secrets hors du dépôt | S |
| 3 | Journal d'audit | M |
| 4 | Test de charge avec chiffres (BNF1) | M |
| 5 | MQTT authentifié, ACL par Porteur, persistance du broker | M |
| 6 | Indicateurs IA interprétables, périmètre du technicien | S |
| 7 | Notification e-mail des alertes critiques (BF5) | M |
| 8 | Fiabiliser Kafka (topic `parc` compacté, outbox) | M à L |
| 9 | OpenAPI (springdoc) et couverture JaCoCo | S à M |
| 10 | Observabilité minimale (BNF7) | M |
| 11 | Arabe et rtl (BNF8) | M |
| 12 | Planifier un contenu d'écran (BF6), auteur des déplacements (BF2) | S + S |
| 13 | Défauts de recette, puis rejouer les tests 2 à 11 | S |
| 14 | Évaluation honnête de l'IA | M |
| 15 | Kubernetes minimal et CI GitHub Actions | M à L |

---

## 1. Aligner le cahier des charges sur la réalité (S)

- **Pourquoi :** le jury lira le cahier avant le code et verra les écarts en quelques minutes. Mieux vaut les assumer par écrit.
- **Écarts à corriger :**
  - Pile technique annoncée mais absente : Eureka, Config Server, Redis, Angular Material, ngx-charts, TimescaleDB, Loki, SonarQube, Testcontainers, Cypress, JMeter. Les graphiques sont en SVG maison.
  - « 8 microservices » : il y en a 9 avec ia-service.
  - « Les services ne s'appellent pas directement » : faux. `commande-service` appelle `telemetry-service` en REST. `intervention-service` appelle `user-service`, `alert-service` et `commande-service`. À justifier : lectures synchrones avec le jeton de l'utilisateur, écritures par événements.
  - Matrice des rôles : le responsable de filiale n'a pas la supervision ni le parc en lecture (il a son espace). La Direction a `lireAlertes` alors que le cahier dit « Statistiques ». Choisir un côté et aligner l'autre.
  - Phrase « Tant que l'authentification n'est pas en place… » : obsolète.
  - Plan de recette : états à jour.
- **Fichiers :** `docs/cahier-des-charges.md`, `docs/architecture.md`, `docs/feuille-de-route.md` (le service IA y figure encore comme « futur »).

## 2. Secrets hors du dépôt (S)

- **Pourquoi :** contredit directement la section « Sécurité » du cahier (secrets dans des Secrets/Vault). Question quasi certaine.
- **État :** `simulateur-secret-demo` et `gestion-utilisateurs-secret-demo` versionnés. Comptes de démo en mot de passe `demo`. Admin Keycloak `admin/admin`.
- **À faire :** `.env` ignoré par git, `.env.example` versionné, variables `${...}` dans docker-compose, mot de passe admin Keycloak non trivial. Conserver les comptes de démo, mais l'indiquer comme tels.
- **Fichiers :** `infra/docker-compose.yml` (lignes ~154 et ~333), `infra/keycloak/realm-tukhnanutha.json` (lignes ~110, ~134, ~152), `infra/keycloak/generer-realm.py`, `simulator/src/main/resources/application.yml` (ligne ~62), `.gitignore`.

## 3. Journal d'audit (M)

- **Pourquoi :** exigé par BF2, BNF4 et la section Sécurité (« qui, quoi, quand » pour chaque commande, alerte acquittée et modification du parc). Aucune table ni trace n'existe. Répond à « qui a envoyé cette commande ? ».
- **À faire :** enregistrer l'utilisateur (`preferred_username`), l'action et l'heure dans commande-service, parc-service et alert-service. Les centraliser (topic `audit` ou table) et les exposer à l'ADMIN. Tracer aussi la télémétrie rejetée (code inconnu ou RETIRE), que le cahier demande dans le journal d'audit.
- **Fichiers :** `parc-service/.../service/ParcService.java`, `commande-service/.../service/CommandeService.java`, `alert-service/.../service/AlerteService.java`, `telemetry-service/.../service/TelemetrieService.java` (rejets), consultation côté ADMIN (reporting-service ou page dédiée).

## 4. Test de charge avec chiffres (M)

- **Pourquoi :** BNF1 (500 Porteurs, alerte en moins de 3 s) est un livrable (« rapport de tests avec mesures réelles ») et il n'existe aucune mesure. Le test révélera les limites réelles.
- **Points à regarder :** un seul broker Kafka avec 1 partition, mesures en PostgreSQL, historique de l'IA en mémoire, un seul consommateur Python.
- **À faire :** lancer `SIMULATEUR_NOMBRE_PORTEURS=500`, mesurer la latence mesure → alerte, le débit Kafka, le CPU et la mémoire, et consigner les chiffres.
- **Fichiers :** `infra/docker-compose.yml`, nouveau dossier de scénario de charge, `docs/tests.md`.

## 5. MQTT authentifié, ACL par Porteur, persistance du broker (M)

- **Pourquoi :** `allow_anonymous true` contredit BNF4 et la section Sécurité (identifiant propre à chaque Porteur, ACL limitant chaque Porteur à ses topics). Tout client du réseau peut publier de fausses mesures, des pannes forcées ou de fausses commandes. `persistence false` fait perdre des messages au redémarrage (BNF3). TLS (8883) si le temps le permet.
- **Fichiers :** `infra/mosquitto/mosquitto.conf`, nouveaux `password_file` et `acl`, configuration MQTT du simulateur, de `telemetry-service` et de `commande-service`, `infra/docker-compose.yml`.

## 6. Indicateurs IA interprétables et périmètre du technicien (S)

- **Pourquoi :** « 2 pannes anticipées sur 1 105 » ruine la démonstration de BF8. La restriction du technicien est un cloisonnement manquant.
- **À faire :**
  - Compter les pannes depuis l'activation de l'IA.
  - Séparer par métrique.
  - Exclure HORS_LIGNE et les Porteurs RETIRE.
  - Ne lister dans `/api/ia/risques` que des prédictions fraîches.
  - Limiter `/api/ia/porteurs/{code}` aux Porteurs de ses interventions.
  - Refuser (409) un entraînement lancé pendant un autre.
- **Fichiers :** `reporting-service/.../domaine/CalculPredictions.java`, `service/IndicateursService.java`, `service/EspacesService.java`, `ia-service/ia/service.py`, `ia/api.py`.

## 7. Notification e-mail des alertes critiques (M)

- **Pourquoi :** exigence fonctionnelle explicite de BF5, absente (aucune dépendance mail). Facile à démontrer avec un faux serveur de courrier en Docker.
- **À faire :** un consommateur du topic `alertes` qui envoie un e-mail pour la sévérité CRITIQUE (destinataires selon le tableau BF5). SMS hors périmètre selon le cahier.
- **Fichiers :** alert-service (nouveau composant sur le topic `alertes`), `backend/alert-service/pom.xml`, `infra/docker-compose.yml` (serveur de courrier de démo).

## 8. Fiabiliser Kafka (M à L)

- **Pourquoi :** répond à BNF3 et à la question la plus technique du jury. Aujourd'hui, un événement est perdu entre le commit en base et l'envoi Kafka si Kafka est arrêté à ce moment. Le topic `parc` était purgé après 7 jours (corrigé : topic compacté et republié au démarrage), alors que alert-service et ia-service le relisent pour reconstruire leur registre.
- **À faire :**
  - Topic `parc` compacté (clé = code du Porteur).
  - Outbox transactionnelle pour parc, interventions et commandes.
  - Démonstration : `docker stop ps-kafka`, une action, `docker start ps-kafka`, aucun événement perdu.
  - Dans ia-service, ignorer un `DEBUT` de panne déjà ouvert (doublons au redémarrage du simulateur).
- **Fichiers :** `parc-service/.../RelaisEvenements.java`, `commande-service/.../DiffusionCommandes.java`, `intervention-service/.../RelaisInterventions.java`, création des topics dans `infra/docker-compose.yml`, `ia-service/ia/historique.py`, `simulator/.../MoteurSimulation.java`.

## 9. OpenAPI (springdoc) et couverture JaCoCo (S à M)

- **Pourquoi :** BNF5 (au moins 70 % de couverture et OpenAPI) et livrable « documentation des API (OpenAPI) ». Ni l'un ni l'autre n'existent. La documentation d'API est écrite à la main (`docs/api.md`).
- **À faire :** springdoc sur les services Spring, JaCoCo avec le chiffre, réactiver `/docs` dans ia-service (FastAPI génère l'OpenAPI).
- **Fichiers :** `backend/pom.xml`, poms des modules, `ia-service/ia/api.py` (`docs_url` et `openapi_url`).

## 10. Observabilité minimale (M)

- **Pourquoi :** BNF7. Seul `actuator/health` est exposé. Fournit aussi les graphiques du test de charge (point 4).
- **À faire :** Micrometer + Prometheus sur les services, un tableau Grafana (mesures par seconde, latence d'alerte, retard Kafka). Loki et traces en perspective.
- **Fichiers :** poms, `application.yml` des services, `infra/docker-compose.yml`, nouveaux `infra/prometheus/` et `infra/grafana/`.

## 11. Arabe et rtl pour la navigation et les espaces filiales (M)

- **Pourquoi :** BNF8 et l'un des quatre éléments différenciants du cahier (« interface en français et en arabe »). Aujourd'hui : français uniquement (`lang="fr"`).
- **À faire :** internationalisation Angular, bascule de la direction du texte, au minimum la navigation, les espaces filiales et les libellés des statuts. Vérifier la mise en page responsive.
- **Fichiers :** `frontend/src/index.html`, `frontend/src/app/app.component.html`, composants de `features/`, `core/modeles.ts` (libellés), nouveaux fichiers de traductions.

## 12. Planifier un contenu d'écran (BF6) et auteur des déplacements (BF2) (S + S)

- **Pourquoi :** deux exigences précises non respectées. BF6 demande de « planifier un contenu d'écran » : `CHANGER_CONTENU_ECRAN` existe sans date ni heure d'effet. BF2 demande l'auteur de chaque déplacement : l'entité garde date et motif seulement.
- **Fichiers :**
  - `commande-service/.../domaine/TypeCommande.java`, `RegleCommande.java`, `CommandeService.java`, formulaire dans `frontend/.../commandes/commandes-porteur.component.ts`.
  - `parc-service/.../domaine/Deplacement.java`, `ParcService.java`, `docs/messages.md`.

## 13. Défauts de recette, puis rejouer les tests 2 à 11 (S)

- **Pourquoi :** un plan de recette avec dix lignes « À tester » est un livrable incomplet. Deux défauts sont déjà relevés dans le cahier : audience affichée avec une décimale (« 462,1 »), carte de « Mes écrans » avec une bande grise. Je ne les ai pas vérifiés dans le code.
- **À faire :** corriger, puis passer les tests 2 à 11 dans le navigateur et mettre à jour la colonne Résultat. Ajouter une ligne pour le cas limite d'un Porteur retiré ou en maintenance.
- **Fichiers :** `reporting-service/.../domaine/espaces/EspaceEcrans.java` (arrondi de l'audience), `frontend/src/app/shared/carte.component.ts`, `docs/cahier-des-charges.md`.

## 14. Évaluation honnête de l'IA (M)

- **Pourquoi :** question la plus probable : l'IA est entraînée sur les données de notre propre simulateur. Le risque a un F1 de 0,20, parce que les pannes aléatoires sont imprévisibles par construction. Seules les batteries qui se vident sont réellement anticipables.
- **À faire :**
  - Métriques séparées par type de panne (batterie faible contre aléatoires).
  - Évaluation sur l'historique réel seul, hors données synthétiques.
  - Seuil de non-régression avant d'activer un nouveau modèle.
  - Page IA : afficher ces métriques et la part de données réelles.
  - Rédiger une section « limites et collecte terrain » pour le rapport.
- **Fichiers :** `ia-service/ia/modeles.py`, `ia/service.py`, `ia/stockage.py`, `frontend/src/app/features/ia/ia.component.ts`, `frontend/src/app/core/modeles.ts`.

## 15. Kubernetes minimal et CI GitHub Actions (M à L)

- **Pourquoi :** BNF6 (« déploiement possible sur Kubernetes ») et livrable « plateforme déployable avec Docker Compose et Kubernetes ». Aucun manifeste ni `.github` n'existe. La CI (build, trois suites de tests, scan d'image) donne aussi de la crédibilité aux tests.
- **À faire :** manifestes Deployment/Service de quelques services (gateway, parc, ia), Secrets, déploiement testé sur un cluster local (kind ou minikube). Workflow qui lance `mvn test` (backend et simulateur), `pytest` et `ng test`.
- **Fichiers :** nouveau dossier `infra/k8s/`, nouveau `.github/workflows/ci.yml`.

---

## Écarts constatés entre le cahier et le code (pour le point 1)

| Cahier | Code |
|---|---|
| 8 microservices | 9 (ia-service en plus) |
| Services qui ne s'appellent qu'à travers Kafka | Appels REST (commande-service → telemetry-service ; intervention-service → user-service, alert-service, commande-service) |
| Mesures en base de séries temporelles (TimescaleDB) | PostgreSQL ordinaire (`Mesure.java`, commentaire sur l'hypertable à venir) |
| Entité Cœur dans le diagramme de classes (sept cœurs créés automatiquement) | Énumération `CoeurPorteur` (commande-service, simulateur), aucune table |
| Eureka, Config Server | Absents (adresses fixées par variables d'environnement) |
| Angular Material, ngx-charts | Absents (composants maison, graphiques SVG) |
| Responsable de filiale : supervision en lecture et parc en lecture | Espace filiale dédié, pas de supervision globale |
| Direction : alertes en statistiques | `lireAlertes` vrai pour la Direction |
| Historique des déplacements avec l'auteur | Date, motif, anciennes et nouvelles positions, pas d'auteur |
| E-mail pour les alertes critiques | Absent |
| Planifier un contenu d'écran | Changement immédiat seulement |
