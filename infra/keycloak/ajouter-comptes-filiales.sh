#!/usr/bin/env bash
# Ajoute les comptes de démo des responsables de filiale manquants (resp.sphair, resp.axgen, resp.aneo, resp.tdc,
# resp.tpot ; mot de passe « demo ») à un realm tukhnanutha DÉJÀ importé.
# Inutile sur une installation neuve : realm-tukhnanutha.json les contient. Idempotent.
# Usage (Git Bash / Linux) : docker exec -i ps-keycloak bash < infra/keycloak/ajouter-comptes-filiales.sh
set -euo pipefail
KC=/opt/keycloak/bin/kcadm.sh
CONF=/tmp/kcadm-filiales.config
REALM=tukhnanutha

$KC config credentials --config "$CONF" --server http://localhost:8080 --realm master \
    --user "${KEYCLOAK_ADMIN:-admin}" --password "${KEYCLOAK_ADMIN_PASSWORD:?Mot de passe administrateur Keycloak requis (variable de .env)}" > /dev/null

# login prénom nom filiale
while read -r login prenom filiale; do
  if [ -z "$($KC get users --config "$CONF" -r "$REALM" -q exact=true -q username="$login" --fields id --format csv --noquotes)" ]; then
    $KC create users --config "$CONF" -r "$REALM" -s username="$login" -s enabled=true \
        -s firstName="$prenom" -s lastName="Responsable $filiale" -s email="$login@demo.tukhnanutha.tn" \
        -s emailVerified=true -s "attributes.filiale=[\"$filiale\"]"
    $KC set-password --config "$CONF" -r "$REALM" --username "$login" --new-password demo
    $KC add-roles --config "$CONF" -r "$REALM" --uusername "$login" --rolename RESPONSABLE_FILIALE
    echo "compte $login créé (filiale $filiale)"
  else
    echo "compte $login déjà présent"
  fi
done <<'COMPTES'
resp.sphair Sami SPH_AIR
resp.axgen Aya AXGEN
resp.aneo Anis ANEO
resp.tdc Tasnim TDC
resp.tpot Talel TPOT
COMPTES
rm -f "$CONF"
