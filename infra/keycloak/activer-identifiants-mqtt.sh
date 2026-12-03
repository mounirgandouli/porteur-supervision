#!/usr/bin/env bash
# À exécuter DANS Keycloak ; le secret vient de son environnement, jamais du dépôt.
set -euo pipefail
umask 077
: "${SIMULATEUR_CLIENT_SECRET:?Secret du client simulateur requis}"
KC=/opt/keycloak/bin/kcadm.sh
CONF=$(mktemp)
CORPS=$(mktemp)
trap 'rm -f "$CONF" "$CORPS"' EXIT
$KC config credentials --config "$CONF" --server http://localhost:8080 --realm master \
  --user "${KEYCLOAK_ADMIN:-admin}" --password "${KEYCLOAK_ADMIN_PASSWORD:?Mot de passe administrateur Keycloak requis (variable de .env)}" >/dev/null 2>&1
if ! $KC get roles/IDENTIFIANTS_MQTT --config "$CONF" -r tukhnanutha >/dev/null 2>&1; then
  $KC create roles --config "$CONF" -r tukhnanutha -s name=IDENTIFIANTS_MQTT >/dev/null 2>&1
fi
CLIENT=$($KC get clients --config "$CONF" -r tukhnanutha -q clientId=simulateur --fields id --format csv --noquotes)
test -n "$CLIENT"
# Le secret est échappé pour JSON : un guillemet, une barre oblique inverse ou un retour à la ligne ne casse plus la requête.
json_echapper() {
  local reste=$1 sortie="" c
  case "$reste" in *$'\n'*|*$'\r'*|*$'\t'*) echo "Un secret ne doit pas contenir de caractère de contrôle." >&2; exit 1;; esac
  # Caractère par caractère : les substitutions ${v//.../...} traitent les barres obliques inverses de façon
  # différente selon la version de bash.
  while [ -n "$reste" ]; do
    c=${reste:0:1}; reste=${reste:1}
    case "$c" in
      '\') sortie+='\\' ;;
      '"') sortie+='\"' ;;
      *) sortie+=$c ;;
    esac
  done
  printf '%s' "$sortie"
}
printf '{"secret":"%s","publicClient":false,"serviceAccountsEnabled":true,"standardFlowEnabled":false,"directAccessGrantsEnabled":false}' \
  "$(json_echapper "$SIMULATEUR_CLIENT_SECRET")" > "$CORPS"
if ! $KC update "clients/$CLIENT" --config "$CONF" -r tukhnanutha -f "$CORPS" >/dev/null 2>&1; then
  echo "Mise à jour du compte de service refusée." >&2
  exit 1
fi
$KC add-roles --config "$CONF" -r tukhnanutha --uusername service-account-simulateur \
  --rolename SIMULATEUR --rolename IDENTIFIANTS_MQTT >/dev/null 2>&1
echo "Compte de service simulateur configuré pour l’accès interne MQTT ; secret masqué."
