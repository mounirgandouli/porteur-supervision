"""Droits sur l'API (jetons signés comme ceux de Keycloak) : 401 sans jeton valide, 403 sans le rôle."""
import pytest
from fastapi.testclient import TestClient

from ia.api import creer_app
from ia.historique import Historique
from ia.securite import Verificateur
from ia.service import ServiceIA
from test_service import mesure, DEPART
from datetime import timedelta

from conftest import AUDIENCE, EMETTEUR

ROLES = ["ADMIN", "OPERATEUR", "DIRECTION", "TECHNICIEN", "RESPONSABLE_FILIALE"]


@pytest.fixture(scope="module")
def client(modeles, cle_rsa):
    service = ServiceIA(Historique(), horloge=lambda: DEPART + timedelta(seconds=10))
    service.modeles = modeles
    service.entrainer = lambda declencheur: {"entraineLe": "maintenant", "declencheur": declencheur}
    for i in range(3):
        service.traiter_mesures([mesure("TN-TUN-001", i, 60 - i)])
    return TestClient(creer_app(service, Verificateur(EMETTEUR, AUDIENCE, cle_publique=cle_rsa.public_key())))


def appeler(client, methode, url, jeton=None):
    entetes = {"Authorization": f"Bearer {jeton}"} if jeton else {}
    return client.request(methode, url, headers=entetes).status_code


@pytest.mark.parametrize("methode,url,autorises", [
    ("GET", "/api/ia/modeles", {"ADMIN"}),
    ("GET", "/api/ia/openapi.json", {"ADMIN"}),
    ("POST", "/api/ia/modeles/entrainement", {"ADMIN"}),
    ("GET", "/api/ia/risques", {"ADMIN", "OPERATEUR", "DIRECTION"}),
    ("GET", "/api/ia/porteurs/TN-TUN-001", {"ADMIN", "OPERATEUR", "DIRECTION", "TECHNICIEN"}),
])
def test_droits_par_role(client, jeton, methode, url, autorises):
    assert appeler(client, methode, url) == 401
    for role in ROLES:
        attendu = 200 if role in autorises else 403
        assert appeler(client, methode, url, jeton(role)) == attendu, (role, url)


def test_jeton_d_un_autre_emetteur_ou_audience(client, jeton):
    assert appeler(client, "GET", "/api/ia/risques", jeton("ADMIN", emetteur="http://pirate/realms/x")) == 401
    assert appeler(client, "GET", "/api/ia/risques", jeton("ADMIN", audience="autre-api")) == 401
    assert appeler(client, "GET", "/api/ia/risques", "pas-un-jeton") == 401


def test_contenus(client, jeton):
    risques = client.get("/api/ia/risques?limite=5", headers={"Authorization": f"Bearer {jeton('OPERATEUR')}"}).json()
    assert risques[0]["porteurCode"] == "TN-TUN-001" and 0 <= risques[0]["risque"] <= 100
    fiche = client.get("/api/ia/porteurs/TN-TUN-001", headers={"Authorization": f"Bearer {jeton('TECHNICIEN')}"})
    assert "anomaliesRecentes" in fiche.json() and fiche.json()["risqueExplication"].startswith("Risque de panne")
    assert client.get("/api/ia/porteurs/INCONNU", headers={"Authorization": f"Bearer {jeton('ADMIN')}"}) \
        .status_code == 404
    modeles = client.get("/api/ia/modeles", headers={"Authorization": f"Bearer {jeton('ADMIN')}"}).json()
    assert modeles["metriques"]["evaluations"] and modeles["importances"]["risque"]
    assert client.get("/sante").json() == {"statut": "UP"}


def test_entrainement_deja_en_cours_donne_409(client, jeton):
    from ia.service import EntrainementEnCours
    service = client.app.state.service
    precedent = service.entrainer

    def refuse(declencheur):
        raise EntrainementEnCours("Un entraînement est déjà en cours.")
    service.entrainer = refuse
    try:
        r = client.post("/api/ia/modeles/entrainement", headers={"Authorization": f"Bearer {jeton('ADMIN')}"})
    finally:
        service.entrainer = precedent
    assert r.status_code == 409 and "déjà en cours" in r.json()["detail"]


def test_description_openapi_reservee_a_admin(client, jeton):
    """BNF5 : la description OpenAPI est servie à l'ADMIN seulement ; les pages /docs de FastAPI restent désactivées."""
    description = client.get("/api/ia/openapi.json", headers={"Authorization": f"Bearer {jeton('ADMIN')}"}).json()
    assert description["openapi"].startswith("3.") and "/api/ia/risques" in description["paths"]
    assert "/api/ia/openapi.json" not in description["paths"]
    for chemin in ("/docs", "/redoc", "/openapi.json"):
        assert client.get(chemin).status_code in (401, 404)


def test_metriques_prometheus_sans_donnee_sensible(client):
    """Supervision technique : /metrics (réseau interne, non routé par la gateway) ne contient que des métriques techniques."""
    reponse = client.get("/metrics")
    assert reponse.status_code == 200
    assert "python_info" in reponse.text
    assert "Bearer" not in reponse.text and "password" not in reponse.text.lower()


def test_assainir_remplace_nan_et_infini_par_null():
    """Un ancien entraînement stocké peut contenir NaN (bornes d'une colonne vide) : la page « IA » ne doit pas faire 500."""
    from ia import api as module_api
    brut = {"metriques": {"autonomie": {"mae_h": float("nan")}, "evaluations": [
        {"periodeReelleEpochS": [float("nan"), float("inf")], "lignes": 3}]}, "historique": [{"metriques": {"x": float("-inf")}}]}
    assert module_api.assainir(brut) == {"metriques": {"autonomie": {"mae_h": None}, "evaluations": [
        {"periodeReelleEpochS": [None, None], "lignes": 3}]}, "historique": [{"metriques": {"x": None}}]}


def test_route_modeles_repond_200_avec_nan(modeles, cle_rsa, jeton):
    service = ServiceIA(Historique(), horloge=lambda: DEPART)
    service.modeles = modeles
    reel = service.etat_modeles
    service.etat_modeles = lambda: {**reel(), "historique": [{"metriques": {"mae_h": float("nan")}}]}
    client = TestClient(creer_app(service, Verificateur(EMETTEUR, AUDIENCE, cle_publique=cle_rsa.public_key())))
    reponse = client.get("/api/ia/modeles", headers={"Authorization": f"Bearer {jeton('ADMIN')}"})
    assert reponse.status_code == 200
    assert reponse.json()["historique"][0]["metriques"]["mae_h"] is None
