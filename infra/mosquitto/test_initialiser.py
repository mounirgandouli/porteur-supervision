"""Tests de initialiser.py : python -m pytest infra/mosquitto (sans Docker ni broker)."""
import importlib.util
import json
import os
import shutil
from pathlib import Path

import pytest

ICI = Path(__file__).parent
SECRETS = {
    "MQTT_PARC_MOT_DE_PASSE": "p" * 30,
    "MQTT_TELEMETRIE_MOT_DE_PASSE": "t" * 30,
    "MQTT_COMMANDES_MOT_DE_PASSE": "c" * 30,
    "MQTT_SIMULATEUR_MOT_DE_PASSE": "s" * 30,
}


@pytest.fixture
def init(tmp_path, monkeypatch):
    for k, v in SECRETS.items():
        monkeypatch.setenv(k, v)
    roles = tmp_path / "roles.json"
    shutil.copy(ICI / "roles.json", roles)
    certs = tmp_path / "certs"
    certs.mkdir()
    for nom in ("ca.crt", "serveur.crt", "serveur.key"):
        (certs / nom).write_text("x")
    spec = importlib.util.spec_from_file_location("initialiser", ICI / "initialiser.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    monkeypatch.setattr(module, "SORTIE", tmp_path / "data" / "dynamic-security.json")
    monkeypatch.setattr(module, "ROLES", roles)
    monkeypatch.setattr(module, "CERTIFICATS", certs)
    monkeypatch.setattr(os, "chown", lambda *a, **k: None, raising=False)
    module.roles_fichier = roles
    module.certs = certs
    return module


def lire(m):
    return json.loads(m.SORTIE.read_text())


def test_premiere_initialisation_cree_comptes_roles_et_acl_par_defaut(init):
    init.initialiser()
    donnees = lire(init)
    assert {c["username"] for c in donnees["clients"]} == set(init.COMPTES)
    assert {r["rolename"] for r in donnees["roles"]} >= {"porteur", "administration", "telemetrie"}
    assert donnees["defaultACLAccess"]["publishClientSend"] is False
    assert all("password" not in c for c in donnees["clients"])  # seul le condensat PBKDF2 est stocké


def test_relance_sans_changement_ne_reecrit_pas_le_fichier(init):
    init.initialiser()
    avant = init.SORTIE.read_bytes()
    init.initialiser()
    assert init.SORTIE.read_bytes() == avant


def test_mot_de_passe_modifie_met_a_jour_le_compte_sans_echec_et_garde_les_porteurs(init, monkeypatch, capsys):
    init.initialiser()
    donnees = lire(init)
    donnees["clients"].append({"username": "TN-SOU-001", "encoded_password": "$7$1000$a$b", "roles": [{"rolename": "porteur"}]})
    init.SORTIE.write_text(json.dumps(donnees))
    ancien = {c["username"]: c["encoded_password"] for c in donnees["clients"]}

    monkeypatch.setenv("MQTT_TELEMETRIE_MOT_DE_PASSE", "nouveau-secret-" + "x" * 20)
    init.initialiser()  # ne doit plus lever SystemExit
    apres = {c["username"]: c["encoded_password"] for c in lire(init)["clients"]}
    assert init.correspond(apres["telemetry-service"], "nouveau-secret-" + "x" * 20)
    assert not init.correspond(apres["telemetry-service"], SECRETS["MQTT_TELEMETRIE_MOT_DE_PASSE"])
    assert apres["parc-service"] == ancien["parc-service"], "les autres comptes ne changent pas"
    assert apres["TN-SOU-001"] == ancien["TN-SOU-001"], "le compte d'un Porteur n'est jamais touché"
    sortie = capsys.readouterr().out
    assert "nouveau-secret" not in sortie and "telemetry-service" in sortie


def test_modification_des_roles_est_appliquee_sans_effacer_le_volume(init):
    init.initialiser()
    definition = json.loads(init.roles_fichier.read_text())
    for role in definition["roles"]:
        if role["rolename"] == "simulateur":
            role["acls"].append({"acltype": "publishClientSend", "topic": "simulateur/etat", "allow": True})
    init.roles_fichier.write_text(json.dumps(definition))
    init.initialiser()
    simulateur = next(r for r in lire(init)["roles"] if r["rolename"] == "simulateur")
    assert any(a["topic"] == "simulateur/etat" for a in simulateur["acls"])


def test_champs_ajoutes_par_le_broker_ne_declenchent_pas_de_reecriture(init):
    init.initialiser()
    donnees = lire(init)
    for role in donnees["roles"]:
        role["textname"] = ""
        for acl in role["acls"]:
            acl["priority"] = 0
    init.SORTIE.write_text(json.dumps(donnees))
    avant = init.SORTIE.read_bytes()
    init.initialiser()
    assert init.SORTIE.read_bytes() == avant


def test_secret_trop_court_est_refuse(init, monkeypatch):
    monkeypatch.setenv("MQTT_PARC_MOT_DE_PASSE", "court")
    with pytest.raises(SystemExit):
        init.initialiser()


def test_certificats_absents_donnent_un_message_clair(init):
    (init.certs / "serveur.key").unlink()
    with pytest.raises(SystemExit) as e:
        init.initialiser()
    assert "generer-certificats.py" in str(e.value)


def test_roles_du_service_identiques_au_fichier_du_broker():
    racine = ICI.parents[1]
    copie = racine / "backend" / "parc-service" / "src" / "main" / "resources" / "mqtt" / "roles.json"
    assert json.loads(copie.read_text(encoding="utf-8")) == json.loads((ICI / "roles.json").read_text(encoding="utf-8"))
