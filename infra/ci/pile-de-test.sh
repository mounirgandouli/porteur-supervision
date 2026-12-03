#!/usr/bin/env bash
# Démarre les dépendances des tests « réels » : PostgreSQL jetable et broker Mosquitto authentifié (compose.test.yml).
# Écrit dans $GITHUB_ENV (CI) ou affiche les `export` à évaluer (local : eval "$(infra/ci/pile-de-test.sh)").
# Arrêt : infra/ci/pile-de-test.sh arreter
set -euo pipefail
cd "$(dirname "$0")/../.."
HOTE="${HOTE_SERVICES:-localhost}"   # nom sous lequel le processus de test voit les conteneurs
if [ "${1:-}" = "arreter" ]; then
  docker rm -f ci-postgres >/dev/null 2>&1 || true
  docker compose --env-file .env.ci -f infra/mosquitto/compose.test.yml down -v >/dev/null 2>&1 || true
  exit 0
fi
[ -f .env.ci ] || infra/ci/generer-env-ci.sh .env.ci >&2
set -a; . ./.env.ci; set +a
docker rm -f ci-postgres >/dev/null 2>&1 || true
docker run -d --name ci-postgres -e POSTGRES_USER=supervision -e POSTGRES_PASSWORD="$POSTGRES_PASSWORD" -e POSTGRES_DB=supervision_test \
  -p 127.0.0.1:55432:5432 --health-cmd "pg_isready -U supervision" --health-interval 2s --health-retries 30 postgres:16-alpine >/dev/null
docker compose --env-file .env.ci -f infra/mosquitto/compose.test.yml up -d >&2
for _ in $(seq 1 60); do
  [ "$(docker inspect -f '{{.State.Health.Status}}' ci-postgres)" = healthy ] && break
  sleep 2
done
sortie() {
  echo "POSTGRES_TEST_URL=jdbc:postgresql://${HOTE}:55432/supervision_test"
  echo "POSTGRES_TEST_USER=supervision"
  echo "POSTGRES_TEST_PASSWORD=${POSTGRES_PASSWORD}"
  echo "MQTT_TEST_BROKER=tcp://${HOTE}:18884"
  for v in MQTT_PARC_MOT_DE_PASSE MQTT_TELEMETRIE_MOT_DE_PASSE MQTT_COMMANDES_MOT_DE_PASSE MQTT_SIMULATEUR_MOT_DE_PASSE; do
    echo "${v}=${!v}"
  done
}
if [ -n "${GITHUB_ENV:-}" ]; then
  while IFS= read -r l; do
    case "$l" in *PASSWORD*|*MOT_DE_PASSE*) echo "::add-mask::${l#*=}" ;; esac
  done < <(sortie)
  sortie >> "$GITHUB_ENV"
else
  sortie | sed 's/^/export /'
fi
