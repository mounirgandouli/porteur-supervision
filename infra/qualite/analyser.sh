#!/usr/bin/env bash
# Analyse de qualité locale : démarre SonarQube (profil Docker « qualite »), analyse le backend, le simulateur, le frontend
# et ia-service avec leur couverture, affiche bugs / vulnérabilités / code smells / duplication / couverture, puis ARRÊTE SonarQube.
#   infra/qualite/analyser.sh                    # analyse complète puis arrêt de SonarQube
#   QUALITE_GARDER=1 infra/qualite/analyser.sh   # laisse SonarQube allumé (http://localhost:9000, admin + mot de passe de .env.local)
# Prérequis : Docker, bash (Git Bash sous Windows), Node 20+ (frontend), Python 3.12 (ia-service). Jamais `down -v`.
set -euo pipefail
cd "$(dirname "$0")/../.."
RACINE_DOCKER="$(pwd -W 2>/dev/null || pwd)"      # chemin lisible par Docker (Windows : C:/...)
export MSYS_NO_PATHCONV=1
HOTE="${QUALITE_HOTE:-host.docker.internal}"     # nom de l'hôte vu depuis les conteneurs d'analyse
URL_HOTE="http://${HOTE}:9000"
URL="http://localhost:9000"
SORTIE="infra/qualite/rapports"; mkdir -p "$SORTIE"
ENV_LOCAL=".env.local"                            # ignoré par Git : contient le mot de passe SonarQube local
MAVEN_IMAGE="maven:3.9-eclipse-temurin-21"
ENV_DOCKER="$(mktemp)"

arreter() {
  rm -f "$ENV_DOCKER"
  infra/ci/pile-de-test.sh arreter || true
  if [ "${QUALITE_GARDER:-0}" != 1 ]; then
    docker compose --profile qualite stop sonarqube >/dev/null 2>&1 || true
    echo ">> SonarQube arrêté (volumes conservés : sonar_data, sonar_extensions, sonar_logs)."
  fi
}
trap arreter EXIT

echo ">> Démarrage de SonarQube (profil qualite)"
docker compose --profile qualite up -d sonarqube >/dev/null
until [ "$(docker inspect -f '{{.State.Health.Status}}' ps-sonarqube 2>/dev/null)" = healthy ]; do sleep 5; done

# Mot de passe administrateur : admin/admin au premier démarrage, remplacé par une valeur aléatoire gardée dans .env.local.
if ! grep -q '^SONAR_ADMIN_PASSWORD=' "$ENV_LOCAL" 2>/dev/null; then
  nouveau="Sq$(openssl rand -hex 12)!A"
  curl -fsS -u admin:admin -X POST "$URL/api/users/change_password" -d "login=admin" -d "previousPassword=admin" \
       --data-urlencode "password=$nouveau" >/dev/null \
    || { echo "Mot de passe admin inconnu : renseignez SONAR_ADMIN_PASSWORD dans $ENV_LOCAL" >&2; exit 1; }
  echo "SONAR_ADMIN_PASSWORD=$nouveau" >> "$ENV_LOCAL"
fi
MDP="$(grep '^SONAR_ADMIN_PASSWORD=' "$ENV_LOCAL" | cut -d= -f2-)"
JETON="$(curl -fsS -u "admin:$MDP" -X POST "$URL/api/user_tokens/generate" -d "name=analyse-$(date +%s)" \
        | python -c "import sys,json;print(json.load(sys.stdin)['token'])")"

echo ">> Dépendances de test (PostgreSQL + Mosquitto) pour que les tests « réels » comptent dans la couverture"
eval "$(HOTE_SERVICES=$HOTE infra/ci/pile-de-test.sh)"
env | grep -E '^(POSTGRES_TEST_|MQTT_)' > "$ENV_DOCKER"

maven() {   # $1 = dossier (backend|simulator) ; copie dans le conteneur : bien plus rapide que le montage Windows
  docker run --rm --env-file "$ENV_DOCKER" -v "$RACINE_DOCKER/$1:/src:ro" -v "$HOME/.m2:/root/.m2" "$MAVEN_IMAGE"     bash -c 'cp -r /src /w && cd /w && mvn -B -ntp verify org.sonarsource.scanner.maven:sonar-maven-plugin:4.0.0.4121:sonar -Dsonar.host.url="$0" -Dsonar.token="$1"' "$URL_HOTE" "$JETON"
}
scanner() {  # $1 = dossier contenant sonar-project.properties
  docker run --rm -e SONAR_HOST_URL="$URL_HOTE" -e SONAR_TOKEN="$JETON" -v "$RACINE_DOCKER/$1:/usr/src" sonarsource/sonar-scanner-cli:11.1
}

echo ">> Backend (Maven + JaCoCo)";    maven backend
echo ">> Simulateur (Maven + JaCoCo)"; maven simulator
echo ">> Frontend (Jest + lcov)"
( cd frontend && npm ci --no-audit --no-fund >/dev/null && npm run test:couverture >/dev/null )
scanner frontend
echo ">> ia-service (pytest + couverture)"
( cd backend/ia-service && python -m pip install -q -r requirements-test.txt pytest-cov==5.0.0 \
  && python -m pytest --cov=ia --cov-report=xml:coverage.xml --junitxml=rapport-pytest.xml -q )
scanner backend/ia-service

echo ">> Attente du traitement des analyses"
for cle in porteur-supervision-backend porteur-supervision-simulateur porteur-supervision-frontend porteur-supervision-ia-service; do
  for _ in $(seq 1 60); do
    file="$(curl -fsS -u "$JETON:" "$URL/api/ce/component?component=$cle" \
            | python -c "import sys,json;d=json.load(sys.stdin);print(len(d.get('queue',[])))")"
    [ "$file" = 0 ] && break
    sleep 5
  done
done

echo ">> Résultats"
python infra/qualite/resume_sonar.py "$URL" "$JETON" | tee "$SORTIE/resultats-sonar.md"
