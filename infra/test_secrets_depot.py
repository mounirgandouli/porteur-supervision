"""Garde-fous sur les secrets : python -m pytest infra -q (depuis la racine du dépôt).

- aucun secret connu en clair dans les fichiers suivis par Git (hors documents d'audit qui citent l'ancien état) ;
- l'échappement JSON des scripts Keycloak produit toujours un JSON valide, même pour des valeurs piégeuses ;
- les comptes de démonstration « demo » restent signalés comme tels.
"""
import json
import re
import shutil
import subprocess
from pathlib import Path

import pytest

RACINE = Path(__file__).resolve().parents[1]
# Documents qui décrivent l'ancien état (audit, journal de corrections) : ils peuvent citer ces valeurs.
EXCLUS = {"docs/AUDIT.md", "docs/NOUVEAUTES.md", "docs/PROGRESSION-CORRECTIONS.md", "infra/test_secrets_depot.py"}
INTERDITS = [
    r"gestion-utilisateurs-secret-demo",
    r"simulateur-secret-demo",
    r"POSTGRES_PASSWORD:\s*supervision\s*$",
    r"SPRING_DATASOURCE_PASSWORD:\s*supervision\s*$",
    r"KEYCLOAK_ADMIN_PASSWORD:\s*admin\s*$",
    r"supervision:supervision@",
    r"^\s*password:\s*supervision\s*$",
    r"KEYCLOAK_ADMIN_PASSWORD:-admin",
    r"--password\s+admin\b",
]


def fichiers_suivis():
    sortie = subprocess.run(["git", "ls-files", "-z"], cwd=RACINE, capture_output=True, check=True).stdout
    for nom in sortie.decode("utf-8").split("\0"):
        if not nom or nom in EXCLUS or nom.startswith("docs/rapport-"):
            continue
        yield nom


def test_aucun_secret_connu_en_clair_dans_le_depot():
    trouves = []
    for nom in fichiers_suivis():
        chemin = RACINE / nom
        if not chemin.is_file() or chemin.suffix in {".png", ".jpg", ".pdf", ".ico", ".woff2", ".woff"}:
            continue
        try:
            texte = chemin.read_text(encoding="utf-8")
        except (UnicodeDecodeError, OSError):
            continue
        for numero, ligne in enumerate(texte.splitlines(), 1):
            for motif in INTERDITS:
                if re.search(motif, ligne):
                    trouves.append(f"{nom}:{numero}")
    assert not trouves, "Secret en clair : " + ", ".join(trouves)


def test_env_est_ignore_et_aucun_env_nest_suivi():
    suivis = subprocess.run(["git", "ls-files", ".env", "infra/mosquitto/certs"], cwd=RACINE,
                            capture_output=True, text=True, check=True).stdout.split()
    assert suivis == []


def test_les_comptes_de_demo_sont_marques_comme_tels():
    securite = (RACINE / "docs" / "securite.md").read_text(encoding="utf-8")
    assert "démonstration" in securite and "demo" in securite


def _fonction_json_echapper(script: Path) -> str:
    texte = script.read_text(encoding="utf-8")
    m = re.search(r"json_echapper\(\) \{.*?\n\}", texte, re.S)
    assert m, f"json_echapper absente de {script.name}"
    return m.group(0)


BASH = shutil.which("bash")


def _executer(programme: str, valeur: str, tmp_path: Path):
    """Écrit le programme dans un fichier : passer du code shell à `bash -c` sous Windows altère les barres obliques."""
    fichier = tmp_path / "essai.sh"
    fichier.write_bytes(programme.encode("utf-8"))
    return subprocess.run([BASH, str(fichier)], capture_output=True, env={"VALEUR": valeur, "PATH": "/usr/bin:/bin"})


VALEURS_PIEGEUSES = [
    "simple",
    'avec"guillemet',
    "barre\\inverse",
    'les"deux\\"ensemble\\\\',
    "apostrophe'x",
    "dollar$HOME et `backtick`",
    "unicode-é-ç",
    '{"a":1}',
]


@pytest.mark.skipif(BASH is None, reason="bash indisponible")
@pytest.mark.parametrize("script", ["activer-identifiants-mqtt.sh", "mettre-a-jour-secrets.sh"])
@pytest.mark.parametrize("valeur", VALEURS_PIEGEUSES)
def test_echappement_json_des_scripts_keycloak(script, valeur, tmp_path):
    fonction = _fonction_json_echapper(RACINE / "infra" / "keycloak" / script)
    programme = fonction + "\nprintf '{\"secret\":\"%s\"}' \"$(json_echapper \"$VALEUR\")\"\n"
    resultat = _executer(programme, valeur, tmp_path)
    assert resultat.returncode == 0, resultat.stderr
    assert json.loads(resultat.stdout.decode("utf-8"))["secret"] == valeur


@pytest.mark.skipif(BASH is None, reason="bash indisponible")
def test_un_secret_avec_retour_a_la_ligne_est_refuse(tmp_path):
    fonction = _fonction_json_echapper(RACINE / "infra" / "keycloak" / "mettre-a-jour-secrets.sh")
    resultat = _executer(fonction + "\njson_echapper \"$VALEUR\"\n", "a\nb", tmp_path)
    assert resultat.returncode != 0


def test_appliquer_secrets_ps1_construit_un_fichier_d_environnement_correct():
    """Défaut trouvé en direct : en PowerShell, @('A=' + $x, 'B=' + $y) lie la virgule avant « + » et produit un tableau
    mal formé ; les scripts recevaient alors des variables vides. On exécute la vraie fonction avec des valeurs factices."""
    import shutil
    powershell = shutil.which("powershell") or shutil.which("pwsh")
    if not powershell:
        import pytest
        pytest.skip("PowerShell absent")
    texte = (RACINE / "infra" / "appliquer-secrets.ps1").read_text(encoding="utf-8-sig")
    m = re.search(r"function New-LignesSecrets.*?\n\}\n", texte, re.S)
    assert m, "fonction New-LignesSecrets introuvable"
    commande = (m.group(0) + "\n$v = @{ KEYCLOAK_ADMIN='root'; KEYCLOAK_ADMIN_PASSWORD='kp'; SIMULATEUR_CLIENT_SECRET='sc'; "
                "GESTION_UTILISATEURS_CLIENT_SECRET='gc'; POSTGRES_PASSWORD='pg' }\n"
                "New-LignesSecrets $v 'ancien' | ForEach-Object { $_ }")
    sortie = subprocess.run([powershell, "-NoProfile", "-Command", commande], capture_output=True, text=True, check=True)
    assert sortie.stdout.split() == ["KEYCLOAK_ADMIN=root", "KEYCLOAK_ADMIN_PASSWORD=kp", "SIMULATEUR_CLIENT_SECRET=sc",
                                     "GESTION_UTILISATEURS_CLIENT_SECRET=gc", "POSTGRES_NOUVEAU_MOT_DE_PASSE=pg",
                                     "KEYCLOAK_ANCIEN_MOT_DE_PASSE=ancien"]


def test_mettre_a_jour_secrets_ne_supprime_plus_les_comptes_de_service():
    """Garde statique (le test réel, avec Keycloak, est infra/keycloak/test-conservation-roles.sh). « update -f » REMPLACE
    la représentation du client : un corps réduit à {"secret"} supprime le compte de service et ses rôles."""
    texte = (RACINE / "infra" / "keycloak" / "mettre-a-jour-secrets.sh").read_text(encoding="utf-8")
    corps = re.search(r"printf '(\{\"secret\".*?\})'", texte, re.S)
    assert corps, "corps de la mise à jour du client introuvable"
    assert '"serviceAccountsEnabled":true' in corps.group(1), "le corps doit redire serviceAccountsEnabled"
    dernier_appel = texte.rindex("mettre_a_jour_client gestion-utilisateurs")
    for role in ("SIMULATEUR", "manage-users"):
        assert texte.find(role, dernier_appel) != -1, f"le rôle {role} doit être réaffirmé APRÈS les mises à jour de clients"
