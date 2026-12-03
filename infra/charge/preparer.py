"""Prépare une pile de test de charge jetable, sans toucher à la pile réelle ni à son .env.

- charge.env : secrets aléatoires propres au test (jamais ceux de .env)
- charge.json : le compose du dépôt résolu, sans container_name, avec 500 Porteurs simulés
Usage : python preparer.py <racine_du_depot> <dossier_de_sortie>
"""
import base64
import json
import os
import secrets
import subprocess
import sys

racine, sortie = sys.argv[1], sys.argv[2]
os.makedirs(sortie, exist_ok=True)


def mdp():
    return secrets.token_hex(12)


env = {
    "MQTT_PARC_MOT_DE_PASSE": mdp(), "MQTT_TELEMETRIE_MOT_DE_PASSE": mdp(), "MQTT_COMMANDES_MOT_DE_PASSE": mdp(),
    "MQTT_SIMULATEUR_MOT_DE_PASSE": mdp(), "MQTT_CLE_CHIFFREMENT": base64.b64encode(secrets.token_bytes(32)).decode(),
    "SIMULATEUR_CLIENT_SECRET": mdp(), "GESTION_UTILISATEURS_CLIENT_SECRET": mdp(),
    "KEYCLOAK_ADMIN": "admin", "KEYCLOAK_ADMIN_PASSWORD": mdp(), "POSTGRES_PASSWORD": mdp(),
}
chemin_env = os.path.join(sortie, "charge.env")
with open(chemin_env, "w", encoding="utf-8", newline="\n") as f:
    for k, v in env.items():
        f.write(f"{k}={v}\n")

brut = subprocess.run(
    ["docker", "compose", "-p", "porteur-charge", "--env-file", chemin_env, "-f",
     os.path.join(racine, "infra", "docker-compose.yml"), "config", "--format", "json"],
    capture_output=True, check=True, text=True, encoding="utf-8").stdout
conf = json.loads(brut)
conf["name"] = "porteur-charge"
for nom, service in conf["services"].items():
    service.pop("container_name", None)
sim = conf["services"]["simulator"]
sim["environment"]["SIMULATEUR_NOMBRE_PORTEURS"] = "500"
for nom, vol in conf.get("volumes", {}).items():
    vol["name"] = "porteur-charge_" + nom
with open(os.path.join(sortie, "charge.json"), "w", encoding="utf-8", newline="\n") as f:
    json.dump(conf, f, ensure_ascii=False, indent=1)
print("services :", ", ".join(conf["services"]))
print("volumes  :", ", ".join(v["name"] for v in conf.get("volumes", {}).values()))
print("simulateur :", sim["environment"]["SIMULATEUR_NOMBRE_PORTEURS"], "Porteurs")
