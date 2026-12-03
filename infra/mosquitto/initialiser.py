"""Initialisation hors ligne de Mosquitto (dynamic-security) : aucun secret en sortie standard.

Exécutée avant le démarrage du broker, à chaque `docker compose up` :
- crée la configuration au premier lancement ;
- ensuite, ne réécrit le fichier que si quelque chose a réellement changé (mot de passe d'un compte de service dans
  .env, rôles/ACL de roles.json). Les comptes des Porteurs ne sont jamais touchés ;
- un mot de passe modifié met à jour le compte existant (plus d'échec au démarrage).
Si le fichier est réécrit alors que le broker tourne déjà, il faut le redémarrer :
    docker compose up -d --force-recreate mqtt-initialisation mosquitto
Les changements de rôles/ACL peuvent aussi être appliqués broker démarré : POST /api/parc/mqtt/resynchronisation (ADMIN).
"""
import base64
import hashlib
import hmac
import json
import os
from pathlib import Path

SORTIE = Path(os.getenv("MQTT_CONFIGURATION", "/mosquitto/data/dynamic-security.json"))
ROLES = Path(os.getenv("MQTT_ROLES", "/roles.json"))
CERTIFICATS = Path(os.getenv("MQTT_CERTIFICATS", "/mosquitto/certs"))
COMPTES = {
    "parc-service": ("MQTT_PARC_MOT_DE_PASSE", "administration"),
    "telemetry-service": ("MQTT_TELEMETRIE_MOT_DE_PASSE", "telemetrie"),
    "commande-service": ("MQTT_COMMANDES_MOT_DE_PASSE", "commandes"),
    "simulateur": ("MQTT_SIMULATEUR_MOT_DE_PASSE", "simulateur"),
}


def encoder(secret):
    sel = os.urandom(64)
    derive = hashlib.pbkdf2_hmac("sha512", secret.encode(), sel, 1000)
    b64 = lambda b: base64.b64encode(b).decode()
    return "$7$1000$" + b64(sel) + "$" + b64(derive)


def correspond(encode, secret):
    """Vrai si le mot de passe encodé du broker correspond déjà au secret de .env."""
    parties = (encode or "").split("$")
    if len(parties) != 5 or parties[1] != "7":
        return False
    derive = hashlib.pbkdf2_hmac("sha512", secret.encode(), base64.b64decode(parties[3]), int(parties[2]))
    return hmac.compare_digest(derive, base64.b64decode(parties[4]))


def normaliser(roles):
    """Forme comparable : le broker ajoute ses propres champs (priorité, descriptions) en sauvegardant."""
    return sorted(
        ({"rolename": r["rolename"],
          "acls": sorted((a["acltype"], a["topic"], bool(a.get("allow", True))) for a in r.get("acls", []))}
         for r in roles),
        key=lambda r: r["rolename"])


def verifier_certificats():
    """TLS obligatoire sauf MQTT_TLS_REQUIS=false : échec clair si les certificats n'ont pas été générés."""
    if os.getenv("MQTT_TLS_REQUIS", "true").lower() == "false":
        return
    manquants = [n for n in ("ca.crt", "serveur.crt", "serveur.key") if not (CERTIFICATS / n).is_file()]
    if manquants:
        raise SystemExit("Certificats MQTT absents (" + ", ".join(manquants) + ") : exécuter "
                         "python infra/mosquitto/generer-certificats.py puis relancer (voir docs/mqtt.md).")


def initialiser():
    verifier_certificats()
    definition = json.loads(ROLES.read_text(encoding="utf-8"))
    roles = definition["roles"]
    default_acl = definition["defaultACLAccess"]
    existant = SORTIE.exists()
    donnees = json.loads(SORTIE.read_text()) if existant else {"clients": []}
    par_nom = {c["username"]: c for c in donnees.get("clients", [])}
    modifie = not existant
    clients = [c for c in donnees.get("clients", []) if c["username"] not in COMPTES]
    for compte, (variable, role) in COMPTES.items():
        secret = os.environ.get(variable, "")
        if len(secret) < 24:
            raise SystemExit("Secret de service absent ou trop court : " + variable)
        courant = par_nom.get(compte)
        if courant and correspond(courant.get("encoded_password"), secret) \
                and [r.get("rolename") for r in courant.get("roles", [])] == [role]:
            clients.append(courant)
            continue
        if courant:
            print("Compte de service mis à jour : " + compte + " (mot de passe ou rôle modifié, secrets masqués).")
        clients.append({"username": compte, "encoded_password": encoder(secret), "roles": [{"rolename": role}]})
        modifie = True
    if normaliser(donnees.get("roles", [])) != normaliser(roles):
        modifie = True
        print("Rôles et ACL mis à jour depuis roles.json.")
    if donnees.get("defaultACLAccess") != default_acl:
        modifie = True
    if not modifie:
        print("Configuration MQTT inchangée (secrets vérifiés, masqués).")
        return
    donnees.update(clients=clients, roles=roles, defaultACLAccess=default_acl)
    SORTIE.parent.mkdir(parents=True, exist_ok=True)
    temporaire = SORTIE.with_suffix(".tmp")
    temporaire.write_text(json.dumps(donnees), encoding="utf-8")
    temporaire.chmod(0o600)
    os.chown(temporaire, 1883, 1883)
    temporaire.replace(SORTIE)
    os.chown(SORTIE.parent, 1883, 1883)
    print("Comptes de service et ACL MQTT enregistrés (secrets masqués)."
          + (" Si le broker tourne déjà, le redémarrer." if existant else ""))


if __name__ == "__main__":
    initialiser()
