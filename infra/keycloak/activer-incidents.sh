#!/usr/bin/env bash
# Ajoute à un realm tukhnanutha DÉJÀ importé ce qu'il faut au service Incidents (BF11) : le rôle technique
# DESTINATAIRES_NOTIFICATION et le client confidentiel « incident-service » (client_credentials uniquement, audience
# supervision-api) dont le compte de service porte ce rôle. Inutile sur une installation neuve : realm-tukhnanutha.json
# contient déjà tout. Idempotent ; le secret vient de l'environnement (INCIDENTS_CLIENT_SECRET) et n'est jamais affiché.
#
# Usage, depuis la racine du dépôt (Git Bash) :
#   docker exec -i -e INCIDENTS_CLIENT_SECRET="$(grep '^INCIDENTS_CLIENT_SECRET=' .env | cut -d= -f2-)" -e KEYCLOAK_ADMIN_PASSWORD="$(grep '^KEYCLOAK_ADMIN_PASSWORD=' .env | cut -d= -f2-)" ps-keycloak bash < infra/keycloak/activer-incidents.sh
#
# Les mises à jour se font champ par champ (-s) : « update -f » REMPLACERAIT la représentation du client et ferait perdre
# ses rôles au compte de service (voir mettre-a-jour-secrets.sh). Les comptes de service des autres clients ne sont pas
# touchés, leurs rôles sont seulement relus à la fin.
set -euo pipefail
umask 077
: "${INCIDENTS_CLIENT_SECRET:?Secret du client incident-service requis (variable de .env)}"
case "$INCIDENTS_CLIENT_SECRET" in *$'\n'*|*$'\r'*|*$'\t'*) echo "Un secret ne doit pas contenir de caractère de contrôle." >&2; exit 1;; esac
KC=/opt/keycloak/bin/kcadm.sh
CONF=$(mktemp)
trap 'rm -f "$CONF"' EXIT
REALM=tukhnanutha

$KC config credentials --config "$CONF" --server http://localhost:8080 --realm master \
    --user "${KEYCLOAK_ADMIN:-admin}" --password "${KEYCLOAK_ADMIN_PASSWORD:?Mot de passe administrateur Keycloak requis (variable de .env)}" > /dev/null

# 1. rôle technique
if $KC get "roles/DESTINATAIRES_NOTIFICATION" --config "$CONF" -r "$REALM" >/dev/null 2>&1; then
  echo "rôle DESTINATAIRES_NOTIFICATION déjà présent"
else
  $KC create roles --config "$CONF" -r "$REALM" -s name=DESTINATAIRES_NOTIFICATION \
      -s 'description=Accès interne aux adresses e-mail des destinataires d'"'"'escalade, compte de service Incidents uniquement' >/dev/null
  echo "rôle DESTINATAIRES_NOTIFICATION créé"
fi

# 2. client confidentiel, compte de service, aucun flux interactif
ID=$($KC get clients --config "$CONF" -r "$REALM" -q clientId=incident-service --fields id --format csv --noquotes)
if [ -z "$ID" ]; then
  $KC create clients --config "$CONF" -r "$REALM" \
      -s clientId=incident-service -s 'name=Service Incidents (compte de service, lecture des destinataires d'"'"'escalade)' \
      -s enabled=true -s publicClient=false -s clientAuthenticatorType=client-secret \
      -s secret="$INCIDENTS_CLIENT_SECRET" -s serviceAccountsEnabled=true \
      -s standardFlowEnabled=false -s directAccessGrantsEnabled=false >/dev/null
  ID=$($KC get clients --config "$CONF" -r "$REALM" -q clientId=incident-service --fields id --format csv --noquotes)
  echo "client incident-service créé"
else
  # champ par champ : le secret change, rien d'autre n'est remplacé
  $KC update "clients/$ID" --config "$CONF" -r "$REALM" -s secret="$INCIDENTS_CLIENT_SECRET" \
      -s publicClient=false -s serviceAccountsEnabled=true -s standardFlowEnabled=false -s directAccessGrantsEnabled=false >/dev/null
  echo "client incident-service déjà présent : secret aligné (valeur masquée)"
fi

# 3. audience « supervision-api » dans le jeton (sinon user-service refuse le jeton)
if [ -z "$($KC get "clients/$ID/protocol-mappers/models" --config "$CONF" -r "$REALM" --fields name --format csv --noquotes | grep -x 'audience supervision-api' || true)" ]; then
  $KC create "clients/$ID/protocol-mappers/models" --config "$CONF" -r "$REALM" \
      -s 'name=audience supervision-api' -s protocol=openid-connect -s protocolMapper=oidc-audience-mapper \
      -s 'config."included.custom.audience"=supervision-api' -s 'config."access.token.claim"=true' \
      -s 'config."id.token.claim"=false' -s 'config."introspection.token.claim"=true' >/dev/null
  echo "mapper d'audience ajouté"
fi

# 4. rôle du compte de service
$KC add-roles --config "$CONF" -r "$REALM" --uusername service-account-incident-service --rolename DESTINATAIRES_NOTIFICATION
ROLES=$($KC get-roles --config "$CONF" -r "$REALM" --uusername service-account-incident-service --effective --fields name --format csv --noquotes || true)
if ! printf '%s\n' "$ROLES" | grep -qx DESTINATAIRES_NOTIFICATION; then
  echo "ERREUR : le compte de service incident-service n'a pas le rôle DESTINATAIRES_NOTIFICATION." >&2
  exit 1
fi
echo "compte de service incident-service : rôle DESTINATAIRES_NOTIFICATION vérifié"

# 5. contrôle de non-régression : les autres comptes de service gardent leurs rôles
verifier_service() { # $1 compte, $2 rôle attendu, $3 client du rôle (facultatif : rôle de realm sinon)
  local portee=()
  [ -n "${3:-}" ] && portee=(--cclientid "$3")
  if $KC get-roles --config "$CONF" -r "$REALM" --uusername "$1" "${portee[@]}" --effective --fields name --format csv --noquotes 2>/dev/null | grep -qx "$2"; then
    echo "$1 : rôle $2 conservé"
  else
    echo "ATTENTION : $1 n'a plus le rôle $2 (voir infra/keycloak/mettre-a-jour-secrets.sh)" >&2
  fi
}
verifier_service service-account-simulateur SIMULATEUR
verifier_service service-account-gestion-utilisateurs manage-users realm-management
