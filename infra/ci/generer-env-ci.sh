#!/usr/bin/env bash
# Génère un fichier .env de CI à partir de valeurs ALÉATOIRES de test : aucun vrai secret, rien n'est affiché.
# Usage : infra/ci/generer-env-ci.sh [fichier]   (défaut : .env.ci à la racine du dépôt, ignoré par Git)
set -euo pipefail
sortie="${1:-.env.ci}"
aleatoire() { openssl rand -hex 16; }   # 32 caractères hexadécimaux (>= 24 exigés pour les mots de passe MQTT)
umask 077
{
  echo "# Fichier de CI généré : valeurs aléatoires de test, sans valeur réelle. Ne pas versionner."
  for v in MQTT_PARC_MOT_DE_PASSE MQTT_TELEMETRIE_MOT_DE_PASSE MQTT_COMMANDES_MOT_DE_PASSE MQTT_SIMULATEUR_MOT_DE_PASSE \
           SIMULATEUR_CLIENT_SECRET GESTION_UTILISATEURS_CLIENT_SECRET INCIDENTS_CLIENT_SECRET CAMPAGNES_CLIENT_SECRET \
           KEYCLOAK_ADMIN_PASSWORD POSTGRES_PASSWORD GRAFANA_ADMIN_PASSWORD; do
    echo "${v}=$(aleatoire)"
  done
  echo "MQTT_CLE_CHIFFREMENT=$(openssl rand -base64 32)"
  echo "KEYCLOAK_ADMIN=admin-ci"
  echo "GEMINI_API_KEY="   # vide : assistant en mode « extraits », aucun appel externe en CI
} > "$sortie"
echo "Fichier $sortie généré ($(wc -l < "$sortie") lignes, valeurs non affichées)."
