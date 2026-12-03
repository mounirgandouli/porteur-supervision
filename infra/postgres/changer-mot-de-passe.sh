#!/bin/sh
# À exécuter DANS le conteneur PostgreSQL d'une installation existante : POSTGRES_PASSWORD de .env n'est lu qu'à la
# création du volume pgdata, il ne change pas le mot de passe d'une base déjà initialisée. Ce script l'aligne.
# Le mot de passe passe par la variable POSTGRES_NOUVEAU_MOT_DE_PASSE (jamais dans la ligne de commande SQL) et
# n'est pas affiché. Usage conseillé : infra/appliquer-secrets.ps1 (voir docs/securite.md).
set -eu
: "${POSTGRES_NOUVEAU_MOT_DE_PASSE:?Nouveau mot de passe PostgreSQL requis}"
echo "ALTER USER supervision PASSWORD :'mdp';" |
  psql -U supervision -d supervision -v ON_ERROR_STOP=1 -v mdp="$POSTGRES_NOUVEAU_MOT_DE_PASSE" -f - >/dev/null
echo "Mot de passe PostgreSQL de l'utilisateur supervision : mis à jour."
