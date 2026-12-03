#!/usr/bin/env bash
# À exécuter DANS Keycloak, pour un realm tukhnanutha DÉJÀ importé (les secrets de realm-tukhnanutha.json ne sont
# lus qu'à l'import). Aligne sur les variables d'environnement, sans effacer le volume et sans rien afficher :
#   - le mot de passe de l'administrateur Keycloak (KEYCLOAK_ADMIN_PASSWORD) ;
#   - le secret du client « simulateur » (SIMULATEUR_CLIENT_SECRET) ;
#   - le secret du client « gestion-utilisateurs » (GESTION_UTILISATEURS_CLIENT_SECRET), créé s'il manque.
# Idempotent. Si le mot de passe administrateur actuel n'est pas encore le nouveau, fournir l'ancien dans
# KEYCLOAK_ANCIEN_MOT_DE_PASSE. Usage conseillé : infra/appliquer-secrets.ps1 (voir docs/securite.md).
set -euo pipefail
umask 077
: "${KEYCLOAK_ADMIN_PASSWORD:?Mot de passe administrateur Keycloak requis}"
: "${SIMULATEUR_CLIENT_SECRET:?Secret du client simulateur requis}"
: "${GESTION_UTILISATEURS_CLIENT_SECRET:?Secret du client gestion-utilisateurs requis}"
ADMIN="${KEYCLOAK_ADMIN:-admin}"
REALM=tukhnanutha
KC=/opt/keycloak/bin/kcadm.sh
CONF=$(mktemp)
CORPS=$(mktemp)
trap 'rm -f "$CONF" "$CORPS"' EXIT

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

connecter() { $KC config credentials --config "$CONF" --server http://localhost:8080 --realm master \
  --user "$ADMIN" --password "$1" >/dev/null 2>&1; }

if connecter "$KEYCLOAK_ADMIN_PASSWORD"; then
  echo "Mot de passe administrateur Keycloak : déjà à jour."
elif [ -n "${KEYCLOAK_ANCIEN_MOT_DE_PASSE:-}" ] && connecter "$KEYCLOAK_ANCIEN_MOT_DE_PASSE"; then
  $KC set-password --config "$CONF" -r master --username "$ADMIN" --new-password "$KEYCLOAK_ADMIN_PASSWORD" >/dev/null 2>&1
  connecter "$KEYCLOAK_ADMIN_PASSWORD"
  echo "Mot de passe administrateur Keycloak : mis à jour."
else
  echo "Connexion administrateur impossible : fournir KEYCLOAK_ANCIEN_MOT_DE_PASSE." >&2
  exit 1
fi

mettre_a_jour_client() { # $1 clientId, $2 secret
  local id
  id=$($KC get clients --config "$CONF" -r "$REALM" -q clientId="$1" --fields id --format csv --noquotes)
  if [ -z "$id" ]; then echo "Client $1 absent du realm : ignoré." >&2; return 0; fi
  # ATTENTION : « update -f » REMPLACE la représentation du client (il ne la fusionne pas). Un corps réduit à {"secret"}
  # désactive le compte de service, que Keycloak supprime avec ses rôles ; il est recréé au jeton suivant, vide de rôles
  # (reproduit sur Keycloak 25.0.6 : infra/keycloak/test-conservation-roles.sh). Le corps redit donc ce que le realm
  # demande de ces deux clients : confidentiels, compte de service, aucun flux interactif.
  printf '{"secret":"%s","publicClient":false,"serviceAccountsEnabled":true,"standardFlowEnabled":false,"directAccessGrantsEnabled":false}' \
    "$(json_echapper "$2")" > "$CORPS"
  $KC update "clients/$id" --config "$CONF" -r "$REALM" -f "$CORPS" >/dev/null 2>&1
  echo "Client $1 : secret mis à jour (valeur masquée)."
}
mettre_a_jour_client simulateur "$SIMULATEUR_CLIENT_SECRET"
mettre_a_jour_client gestion-utilisateurs "$GESTION_UTILISATEURS_CLIENT_SECRET"

# Les secrets changent, les droits des comptes de service ne doivent pas se perdre. Réaffirmés APRÈS les mises à jour
# (add-roles est idempotent) : sans SIMULATEUR le service Parc répond 403 et plus aucun Porteur n'émet ; sans les rôles
# realm-management la page Utilisateurs reste sur « Chargement… ».
if $KC add-roles --config "$CONF" -r "$REALM" --uusername service-account-simulateur \
    --rolename SIMULATEUR --rolename IDENTIFIANTS_MQTT >/dev/null 2>&1; then
  echo "Compte de service simulateur : rôles SIMULATEUR et IDENTIFIANTS_MQTT présents."
else
  echo "Rôles du compte de service simulateur non vérifiables (realm ou rôles absents)." >&2
fi
if $KC add-roles --config "$CONF" -r "$REALM" --uusername service-account-gestion-utilisateurs \
    --cclientid realm-management --rolename manage-users --rolename view-users --rolename query-users \
    --rolename view-realm >/dev/null 2>&1; then
  echo "Compte de service gestion-utilisateurs : rôles manage-users, view-users, query-users, view-realm présents."
else
  echo "Rôles du compte de service gestion-utilisateurs non vérifiables (client absent ?)." >&2
fi
