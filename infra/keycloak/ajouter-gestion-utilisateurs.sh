#!/usr/bin/env bash
# Ajoute le client « gestion-utilisateurs » (service Utilisateurs) à un realm tukhnanutha DÉJÀ importé.
# Inutile sur une installation neuve : realm-tukhnanutha.json le contient. Idempotent.
# Usage (Git Bash / Linux) : docker exec -i ps-keycloak bash < infra/keycloak/ajouter-gestion-utilisateurs.sh
set -euo pipefail
: "${GESTION_UTILISATEURS_CLIENT_SECRET:?Secret du client gestion-utilisateurs requis (variable de .env)}"
KC=/opt/keycloak/bin/kcadm.sh
CONF=/tmp/kcadm-gestion.config
REALM=tukhnanutha

$KC config credentials --config "$CONF" --server http://localhost:8080 --realm master \
    --user "${KEYCLOAK_ADMIN:-admin}" --password "${KEYCLOAK_ADMIN_PASSWORD:?Mot de passe administrateur Keycloak requis (variable de .env)}" > /dev/null

if [ -z "$($KC get clients --config "$CONF" -r "$REALM" -q clientId=gestion-utilisateurs --fields id --format csv --noquotes)" ]; then
  $KC create clients --config "$CONF" -r "$REALM" \
      -s clientId=gestion-utilisateurs -s 'name=Service Utilisateurs (compte de service, API d'"'"'administration)' \
      -s enabled=true -s publicClient=false -s clientAuthenticatorType=client-secret \
      -s secret="$GESTION_UTILISATEURS_CLIENT_SECRET" -s serviceAccountsEnabled=true \
      -s standardFlowEnabled=false -s directAccessGrantsEnabled=false
  echo "client gestion-utilisateurs créé"
else
  echo "client gestion-utilisateurs déjà présent"
fi

# Droits limités : utilisateurs et lecture des rôles du realm (ni manage-realm, ni manage-clients).
$KC add-roles --config "$CONF" -r "$REALM" --uusername service-account-gestion-utilisateurs \
    --cclientid realm-management --rolename manage-users --rolename view-users --rolename query-users --rolename view-realm
echo "droits du compte de service : manage-users, view-users, query-users, view-realm"
rm -f "$CONF"
