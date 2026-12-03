#!/usr/bin/env bash
# Test de régression (Docker requis, aucun volume, aucune donnée réelle) : après infra/keycloak/mettre-a-jour-secrets.sh,
# les comptes de service « simulateur » et « gestion-utilisateurs » doivent garder leurs rôles ET les porter dans leur jeton.
#
# Défaut que ce test garde : « kcadm update clients/ID -f {"secret":…} » REMPLACE la représentation du client, désactive
# le compte de service et Keycloak supprime son utilisateur avec ses rôles. Après une migration des secrets, le simulateur
# recevait 403 (Porteurs « Hors ligne ») et la page Utilisateurs restait sur « Chargement… ».
#
# Usage, depuis la racine du dépôt :  bash infra/keycloak/test-conservation-roles.sh
# (SCRIPT_A_TESTER=<chemin relatif> pour essayer une autre version du script, par exemple une ancienne.)
set -uo pipefail
export MSYS_NO_PATHCONV=1
RACINE=$(cd "$(dirname "$0")/../.." && pwd)
NOM=ps-kc-test-roles
IMAGE=quay.io/keycloak/keycloak:25.0.6
ECHECS=0

verifier() { # $1 libellé, $2 attendu, $3 obtenu
  if [ "$2" = "$3" ]; then echo "  OK   $1"; else echo "  ECHEC $1 (attendu « $2 », obtenu « $3 »)"; ECHECS=$((ECHECS+1)); fi
}
contient() { # $1 libellé, $2 rôles requis (virgules), $3 rôles obtenus (virgules) : tous les rôles requis doivent y être
  local manquants="" r
  for r in ${2//,/ }; do case ",$3," in *",$r,"*) ;; *) manquants="$manquants $r";; esac; done
  if [ -z "$manquants" ]; then echo "  OK   $1"; else echo "  ECHEC $1 (rôles manquants :$manquants ; obtenu « $3 »)"; ECHECS=$((ECHECS+1)); fi
}

docker rm -f "$NOM" >/dev/null 2>&1
docker run -d --name "$NOM" -p 127.0.0.1::8080 \
  -e KEYCLOAK_ADMIN=admin -e KEYCLOAK_ADMIN_PASSWORD=ancien-admin \
  -e SIMULATEUR_CLIENT_SECRET=ancien-sim -e GESTION_UTILISATEURS_CLIENT_SECRET=ancien-gest \
  -v "$RACINE/infra/keycloak/realm-tukhnanutha.json:/opt/keycloak/data/import/realm-tukhnanutha.json:ro" \
  "$IMAGE" start-dev --import-realm >/dev/null || { echo "Impossible de lancer Keycloak"; exit 2; }
trap 'docker rm -f "$NOM" >/dev/null 2>&1' EXIT
PORT=$(docker port "$NOM" 8080/tcp | head -1 | sed 's/.*://')
echo "Keycloak jetable sur le port $PORT (realm du dépôt importé)…"
for _ in $(seq 1 60); do
  curl -sf "http://127.0.0.1:$PORT/realms/tukhnanutha/.well-known/openid-configuration" >/dev/null 2>&1 && break
  sleep 3
done

jeton_roles() { # $1 client, $2 secret -> rôles du jeton (realm + realm-management), triés, séparés par des virgules
  curl -s -d "grant_type=client_credentials&client_id=$1" --data-urlencode "client_secret=$2" \
    "http://127.0.0.1:$PORT/realms/tukhnanutha/protocol/openid-connect/token" | python -c "
import sys, json, base64
t = json.load(sys.stdin)
if 'access_token' not in t:
    print('PAS DE JETON'); raise SystemExit
p = t['access_token'].split('.')[1]; p += '=' * (-len(p) % 4)
c = json.loads(base64.urlsafe_b64decode(p))
r = set(c.get('realm_access', {}).get('roles', [])) - {'default-roles-tukhnanutha', 'offline_access', 'uma_authorization'}
r |= set(c.get('resource_access', {}).get('realm-management', {}).get('roles', []))
print(','.join(sorted(r)))"
}

echo "Avant la mise à jour des secrets :"
verifier "simulateur : rôles du jeton" "IDENTIFIANTS_MQTT,SIMULATEUR" "$(jeton_roles simulateur ancien-sim)"
contient "gestion-utilisateurs : rôles du jeton" "manage-users,query-users,view-realm,view-users" "$(jeton_roles gestion-utilisateurs ancien-gest)"

echo "Exécution de mettre-a-jour-secrets.sh avec de NOUVEAUX secrets…"
( cd "$RACINE" && docker cp "${SCRIPT_A_TESTER:-infra/keycloak/mettre-a-jour-secrets.sh}" "$NOM:/tmp/mettre-a-jour-secrets.sh" )
docker exec -e KEYCLOAK_ADMIN=admin -e KEYCLOAK_ADMIN_PASSWORD=nouveau-admin -e KEYCLOAK_ANCIEN_MOT_DE_PASSE=ancien-admin \
  -e SIMULATEUR_CLIENT_SECRET=nouveau-sim -e GESTION_UTILISATEURS_CLIENT_SECRET=nouveau-gest \
  "$NOM" bash /tmp/mettre-a-jour-secrets.sh

echo "Après :"
verifier "simulateur : rôles du jeton avec le NOUVEAU secret" "IDENTIFIANTS_MQTT,SIMULATEUR" "$(jeton_roles simulateur nouveau-sim)"
contient "gestion-utilisateurs : rôles du jeton avec le NOUVEAU secret" "manage-users,query-users,view-realm,view-users" "$(jeton_roles gestion-utilisateurs nouveau-gest)"
verifier "simulateur : l'ancien secret est refusé" "PAS DE JETON" "$(jeton_roles simulateur ancien-sim)"

echo "Idempotence : second passage…"
docker exec -e KEYCLOAK_ADMIN=admin -e KEYCLOAK_ADMIN_PASSWORD=nouveau-admin \
  -e SIMULATEUR_CLIENT_SECRET=nouveau-sim -e GESTION_UTILISATEURS_CLIENT_SECRET=nouveau-gest \
  "$NOM" bash /tmp/mettre-a-jour-secrets.sh >/dev/null
contient "gestion-utilisateurs : rôles après le second passage" "manage-users,query-users,view-realm,view-users" "$(jeton_roles gestion-utilisateurs nouveau-gest)"

if [ "$ECHECS" -eq 0 ]; then echo "TOUT EST OK"; else echo "$ECHECS vérification(s) en échec"; exit 1; fi
