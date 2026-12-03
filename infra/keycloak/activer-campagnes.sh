#!/usr/bin/env bash
# Ajoute à un realm tukhnanutha DÉJÀ importé ce qu'il faut au service Campagnes (BF12) : le rôle technique
# DIFFUSION_CAMPAGNES et le client confidentiel « campagne-service » (client_credentials uniquement, audience
# supervision-api) dont le compte de service porte ce rôle. Inutile sur une installation neuve : realm-tukhnanutha.json
# contient déjà tout. Idempotent ; le secret vient de l'environnement (CAMPAGNES_CLIENT_SECRET) et n'est jamais affiché.
#
# Usage, depuis la racine du dépôt (Git Bash) :
#   docker exec -i -e CAMPAGNES_CLIENT_SECRET="$(grep '^CAMPAGNES_CLIENT_SECRET=' .env | cut -d= -f2-)" -e KEYCLOAK_ADMIN_PASSWORD="$(grep '^KEYCLOAK_ADMIN_PASSWORD=' .env | cut -d= -f2-)" ps-keycloak bash < infra/keycloak/activer-campagnes.sh
#
# Les mises à jour se font champ par champ (-s) : « update -f » REMPLACERAIT la représentation du client et ferait perdre
# ses rôles au compte de service (voir mettre-a-jour-secrets.sh). Les comptes de service des autres clients ne sont pas
# touchés, leurs rôles sont seulement relus à la fin.
set -euo pipefail
umask 077
: "${CAMPAGNES_CLIENT_SECRET:?Secret du client campagne-service requis (variable de .env)}"
case "$CAMPAGNES_CLIENT_SECRET" in *$'\n'*|*$'\r'*|*$'\t'*) echo "Un secret ne doit pas contenir de caractère de contrôle." >&2; exit 1;; esac
KC=/opt/keycloak/bin/kcadm.sh
CONF=$(mktemp)
trap 'rm -f "$CONF"' EXIT
REALM=tukhnanutha

$KC config credentials --config "$CONF" --server http://localhost:8080 --realm master \
    --user "${KEYCLOAK_ADMIN:-admin}" --password "${KEYCLOAK_ADMIN_PASSWORD:?Mot de passe administrateur Keycloak requis (variable de .env)}" > /dev/null

# 1. rôle technique
if $KC get "roles/DIFFUSION_CAMPAGNES" --config "$CONF" -r "$REALM" >/dev/null 2>&1; then
  echo "rôle DIFFUSION_CAMPAGNES déjà présent"
else
  $KC create roles --config "$CONF" -r "$REALM" -s name=DIFFUSION_CAMPAGNES \
      -s 'description=Rôle technique du compte de service Campagnes : changer le contenu d'"'"'un écran et lire l'"'"'état d'"'"'un Porteur' >/dev/null
  echo "rôle DIFFUSION_CAMPAGNES créé"
fi

# 2. client confidentiel, compte de service, aucun flux interactif
ID=$($KC get clients --config "$CONF" -r "$REALM" -q clientId=campagne-service --fields id --format csv --noquotes)
if [ -z "$ID" ]; then
  $KC create clients --config "$CONF" -r "$REALM" \
      -s clientId=campagne-service -s 'name=Service Campagnes (compte de service, changement de contenu des écrans)' \
      -s enabled=true -s publicClient=false -s clientAuthenticatorType=client-secret \
      -s secret="$CAMPAGNES_CLIENT_SECRET" -s serviceAccountsEnabled=true \
      -s standardFlowEnabled=false -s directAccessGrantsEnabled=false >/dev/null
  ID=$($KC get clients --config "$CONF" -r "$REALM" -q clientId=campagne-service --fields id --format csv --noquotes)
  echo "client campagne-service créé"
else
  # champ par champ : le secret change, rien d'autre n'est remplacé
  $KC update "clients/$ID" --config "$CONF" -r "$REALM" -s secret="$CAMPAGNES_CLIENT_SECRET" \
      -s publicClient=false -s serviceAccountsEnabled=true -s standardFlowEnabled=false -s directAccessGrantsEnabled=false >/dev/null
  echo "client campagne-service déjà présent : secret aligné (valeur masquée)"
fi

# 3. audience « supervision-api » dans le jeton (sinon commande-service et telemetry-service refusent le jeton)
if [ -z "$($KC get "clients/$ID/protocol-mappers/models" --config "$CONF" -r "$REALM" --fields name --format csv --noquotes | grep -x 'audience supervision-api' || true)" ]; then
  $KC create "clients/$ID/protocol-mappers/models" --config "$CONF" -r "$REALM" \
      -s 'name=audience supervision-api' -s protocol=openid-connect -s protocolMapper=oidc-audience-mapper \
      -s 'config."included.custom.audience"=supervision-api' -s 'config."access.token.claim"=true' \
      -s 'config."id.token.claim"=false' -s 'config."introspection.token.claim"=true' >/dev/null
  echo "mapper d'audience ajouté"
fi

# 4. rôle du compte de service
$KC add-roles --config "$CONF" -r "$REALM" --uusername service-account-campagne-service --rolename DIFFUSION_CAMPAGNES
ROLES=$($KC get-roles --config "$CONF" -r "$REALM" --uusername service-account-campagne-service --effective --fields name --format csv --noquotes || true)
if ! printf '%s\n' "$ROLES" | grep -qx DIFFUSION_CAMPAGNES; then
  echo "ERREUR : le compte de service campagne-service n'a pas le rôle DIFFUSION_CAMPAGNES." >&2
  exit 1
fi
echo "compte de service campagne-service : rôle DIFFUSION_CAMPAGNES vérifié"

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
