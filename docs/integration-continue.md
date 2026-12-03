# Intégration continue et qualité

Le workflow `.github/workflows/ci.yml` s'exécute à **chaque push et chaque pull request**. Il ne change rien au comportement de
l'application : il construit, teste, mesure et scanne. Aucun secret réel n'y figure : le fichier `.env.ci` est **généré dans le job**
par `infra/ci/generer-env-ci.sh` (valeurs aléatoires de test, jamais affichées ni versionnées).

## Ce que fait le pipeline

| Job | Contenu | Rapports (artefacts) |
| --- | --- | --- |
| `backend` | PostgreSQL 16 et broker Mosquitto authentifié (`infra/mosquitto/compose.test.yml`) démarrés par `infra/ci/pile-de-test.sh`, puis `mvn verify` sur les 10 modules (cache Maven). Les tests `MigrationsFlywayTest`, `SchemaMigreValideParHibernateTest`, `SecuriteBrokerMqttTest` et `IdentifiantsMqttTest` **ne sont plus ignorés**. JaCoCo écrit un rapport par module | `backend-tests` (surefire XML), `backend-couverture-jacoco` (HTML + XML par module), tableau de couverture dans le résumé du job |
| `simulator` | `mvn verify` du simulateur (projet Maven séparé) avec JaCoCo | `simulator-tests-et-couverture` |
| `frontend` | `npm ci`, `npm test` (garde-fou nginx puis Jest), `npm run test:couverture` (lcov), `npm run build` (cache npm) | `frontend-couverture` (lcov + HTML) |
| `ia-service` | `pytest` avec `pytest-cov` (XML) | `ia-service-tests-et-couverture` |
| `infra` | `python -m pytest infra` (aucun secret versionné, initialisation Mosquitto) et `docker compose config` avec le profil `qualite` | — |
| `images` (13 en parallèle) | `docker build` de chaque service (le frontend reçoit `nginx.conf` par `build-contexts`), puis **Trivy** | `trivy-<service>` (JSON), tableau par sévérité dans le résumé |

### Ce qui bloque le pipeline

- un test qui échoue (Maven, Jest, pytest, scripts d'infra) ;
- une compilation ou un build Angular qui échoue ;
- une image qui ne se construit pas ;
- une vulnérabilité **CRITICAL qui a un correctif** (`ignore-unfixed: true`) dans une image : le job `images` du service concerné échoue
  (les autres continuent : `fail-fast: false`). Les vulnérabilités HIGH et inférieures, ou sans correctif, sont listées mais ne bloquent pas ;
- un secret versionné (`infra/test_secrets_depot.py`).

La **couverture ne bloque rien pour l'instant** : elle est seulement affichée (voir [tests](tests.md) pour les chiffres et le seuil visé).

## Lire les rapports

1. Onglet **Actions** du dépôt → exécution → bloc **Summary** : tableau de couverture JaCoCo par module et tableau Trivy par image.
2. Bas de la page de l'exécution, **Artifacts** : télécharger `backend-couverture-jacoco` et ouvrir `<module>/target/site/jacoco/index.html`
   (couverture par paquet, classe, ligne) ; `backend-tests` contient les XML surefire ; `trivy-<service>` le JSON complet des vulnérabilités.
3. Un test en échec : ouvrir l'étape rouge du job, qui affiche le test et la trace.

## Lancer la même chose en local

```bash
# backend + tests PostgreSQL / MQTT « réels » (depuis la racine, Git Bash ou Linux)
eval "$(HOTE_SERVICES=host.docker.internal infra/ci/pile-de-test.sh)"      # PostgreSQL + Mosquitto de test, exporte POSTGRES_TEST_* et MQTT_*
docker run --rm -e POSTGRES_TEST_URL -e POSTGRES_TEST_USER -e POSTGRES_TEST_PASSWORD -e MQTT_TEST_BROKER \
  -e MQTT_PARC_MOT_DE_PASSE -e MQTT_TELEMETRIE_MOT_DE_PASSE -e MQTT_COMMANDES_MOT_DE_PASSE -e MQTT_SIMULATEUR_MOT_DE_PASSE \
  -v "$(pwd -W)/backend:/w" -v "$HOME/.m2:/root/.m2" -w /w maven:3.9-eclipse-temurin-21 mvn -B verify
infra/ci/pile-de-test.sh arreter                                            # arrête PostgreSQL et Mosquitto de test
python infra/ci/resume_couverture.py backend                                # tableau de couverture par module

cd simulator && mvn verify                       # simulateur
cd frontend && npm ci && npm test && npm run test:couverture && npm run build
cd backend/ia-service && pip install -r requirements-test.txt pytest-cov && python -m pytest --cov=ia
python -m pytest infra                           # scripts d'infra
```

Le workflow se valide avec `actionlint` (`docker run --rm -v "$(pwd -W):/repo" -w /repo rhysd/actionlint:1.7.3`). Pour le rejouer en entier,
`act` n'est pas indispensable : chaque étape ci-dessus est la commande exacte du job correspondant.

## SonarQube (analyse locale)

SonarQube est le service `sonarqube` de `infra/docker-compose.yml`, sous le **profil `qualite`** : il ne démarre jamais avec
`docker compose up`. Une seule commande lance l'analyse complète (SonarQube, backend, simulateur, frontend, ia-service, couverture
comprise), affiche les résultats, puis **arrête SonarQube** :

```bash
infra/qualite/analyser.sh          # Git Bash / Linux ;  PowerShell : .\infra\qualite\analyser.ps1
```

Le script crée au premier lancement un mot de passe administrateur aléatoire dans `.env.local` (ignoré par Git) et un jeton d'analyse
jetable. Résultats : tableau affiché et écrit dans `infra/qualite/rapports/resultats-sonar.md` (ignoré par Git) ; détails dans l'interface
http://localhost:9000 avec `QUALITE_GARDER=1 infra/qualite/analyser.sh`. Arrêt manuel : `docker compose --profile qualite stop sonarqube`
(les volumes `sonar_*` sont conservés ; **jamais `docker compose down -v`**, qui supprimerait aussi la base, Kafka et Keycloak).
Les analyses utilisent `sonar-maven-plugin` (backend, simulateur : `sonar.coverage.jacoco.xmlReportPaths` dans les poms), et le
`sonar-scanner-cli` avec `frontend/sonar-project.properties` (lcov) et `backend/ia-service/sonar-project.properties` (coverage.xml).
SonarQube a besoin d'environ 2 Go de mémoire : sur une machine chargée, arrêtez les conteneurs inutiles avant l'analyse.

## Préparer le dépôt GitHub

Le `.gitignore` exclut `.env`, `.env.*` (sauf `.env.example`), `.env.ci`, `.env.local`, les clés et certificats (`*.pem`, `*.key`, `*.p12`,
`*.jks`, `infra/mosquitto/certs/`), les journaux (`*.log`, `logs/`, `verification-*.log`), les sauvegardes (`*.bak`, `*.dump`, `*.sql.gz`), les
dossiers de build (`target/`, `dist/`, `node_modules/`, `.angular/`, `coverage/`, `.scannerwork/`) et les sorties locales (`output/`, `tmp/`).
Vérification : `git ls-files | grep -E "\.env$|\.pem$|\.key$|\.log$"` ne doit rien afficher, et `python -m pytest infra` doit passer.

Créer le dépôt **privé** et pousser (avec le client `gh`, qui ne pousse que sur demande explicite) :

```bash
gh auth login
git remote -v                                         # aucun remote « origin » aujourd'hui
gh repo create porteur-supervision --private --source=. --remote=origin --description "Plateforme de supervision des Porteurs (Tukhnanutha)"
git push -u origin bf8-ia-predictive main             # pousse les deux branches existantes
```

Sans `gh` : créer un dépôt privé vide sur GitHub, puis `git remote add origin git@github.com:<compte>/porteur-supervision.git` et le même `git push`.
Après le premier push, remplacer `<compte>` dans les badges du `README.md` par le nom du compte ou de l'organisation.

## OpenAPI (BNF5)

Chaque service REST publie sa description OpenAPI (springdoc) ; elle est servie **par la gateway, réservée au rôle ADMIN**. Les URL sont
listées dans [api](api.md#documentation-openapi-bnf5).
