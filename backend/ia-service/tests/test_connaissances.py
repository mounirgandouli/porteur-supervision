"""Base de connaissances : import initial, documents métier, retours d'expérience (interventions), droits."""
import json

import pytest
from fastapi.testclient import TestClient

from ia.api import creer_app
from ia.assistant import Assistant
from ia.connaissances import BaseConnaissances, DocumentInvalide, passage_retour
from ia.historique import Historique
from ia.retours import BoucleRetours
from ia.securite import Verificateur
from ia.service import ServiceIA
from ia.stockage import DocumentExistant, Stockage

from conftest import AUDIENCE, EMETTEUR

ALERTES = "# Alertes\n\n## Batterie\n\nUne alerte « Batterie faible » s'ouvre quand la charge de la batterie passe sous 20 %.\n"
CABLAGE = "# Câblage\n\n## Routeur\n\nLe routeur du Porteur se redémarre à distance par la commande « Redémarrer le routeur ».\n"


@pytest.fixture()
def dossier(tmp_path):
    (tmp_path / "alertes.md").write_text(ALERTES, encoding="utf-8")
    (tmp_path / "RECETTE-MANUELLE.md").write_text("# Recette\n\n## Test\n\nTexte de recette à ne pas indexer ici.\n", encoding="utf-8")
    (tmp_path / "fuite.md").write_text("# Config\n\nbatterie\n\nMOT_DE_PASSE=Abcdef0123456789Abcdef\n", encoding="utf-8")
    return tmp_path


@pytest.fixture()
def base():
    return BaseConnaissances(Stockage(), Assistant([]))


def intervention(identifiant=12, code="TN-SOU-001", statut="TERMINEE",
                 rapport="Batterie remplacée, charge revenue à 80 %, Porteur remis en service"):
    return {"id": identifiant, "porteurCode": code, "statut": statut, "rapport": rapport,
            "dateFin": "2026-11-22T17:30:00Z", "champInconnu": "ignoré"}


# ----- import initial -----
def test_import_initial_seulement_si_la_base_est_vide(base, dossier):
    assert base.importer_si_vide(dossier) == ["alertes.md"]  # ni recette, ni fichier avec secret
    assert base.assistant.repondre("batterie faible 20 %")["sources"][0]["fichier"] == "alertes.md"
    (dossier / "autre.md").write_text(CABLAGE, encoding="utf-8")
    assert base.importer_si_vide(dossier) == []  # base non vide : pas de ré-import
    assert [d["source"] for d in base.lister()] == ["alertes.md"]


def test_l_index_est_reconstruit_depuis_la_base_au_demarrage(dossier):
    stockage = Stockage()
    BaseConnaissances(stockage, Assistant([])).importer_si_vide(dossier)
    redemarre = BaseConnaissances(stockage, Assistant([]))
    assert redemarre.recharger() == 1
    assert redemarre.assistant.repondre("batterie faible 20 %")["sources"]


# ----- documents métier -----
def test_ajout_et_suppression_rechargent_l_index_sans_redemarrage(base):
    question = "Comment redémarrer le routeur à distance ?"
    assert base.assistant.repondre(question)["sources"] == []
    document = base.ajouter("cablage.md", CABLAGE)
    assert document["origine"] == "DOCUMENTATION" and document["passages"] == 1
    assert base.assistant.repondre(question)["sources"][0]["fichier"] == "cablage.md"
    assert base.supprimer(document["id"]) is True
    assert base.assistant.repondre(question)["sources"] == []
    assert base.supprimer(document["id"]) is False


def test_documents_refuses(base):
    for nom, contenu in (("sans-extension", CABLAGE), ("../evil.md", CABLAGE), ("vide.md", "x"),
                         ("secret.md", "# S\n\nTOKEN=Abcdef0123456789Abcdef0123\n"), ("gros.md", "a" * 200_001)):
        with pytest.raises(DocumentInvalide):
            base.ajouter(nom, contenu)
    base.ajouter("cablage.md", CABLAGE)
    with pytest.raises(DocumentExistant):
        base.ajouter("cablage.md", CABLAGE)


# ----- retours d'expérience -----
def test_intervention_terminee_devient_un_passage(base):
    assert base.enregistrer_interventions([intervention()]) == 1
    p = base.assistant.passages[0]
    assert p.fichier == "Intervention #12" and p.origine == "RETOUR_EXPERIENCE" and p.porteur == "TN-SOU-001"
    assert p.texte == ("Intervention #12 – Porteur TN-SOU-001 – 22/11/2026 : "
                       "Batterie remplacée, charge revenue à 80 %, Porteur remis en service.")
    doc = base.lister()[0]
    assert doc["source"] == "Intervention #12" and doc["origine"] == "RETOUR_EXPERIENCE" and doc["porteurCode"] == "TN-SOU-001"


def test_interventions_sans_rapport_ou_non_terminees_ignorees(base):
    lot = [intervention(statut="EN_COURS"), intervention(2, rapport=""), intervention(3, rapport="  "),
           {"id": "x"}, {"statut": "TERMINEE"}, intervention(4, rapport="TOKEN=Abcdef0123456789Abcdef0123")]
    assert base.enregistrer_interventions(lot) == 0
    assert base.lister() == []
    assert passage_retour({"id": 1, "porteurCode": "A", "statut": "TERMINEE", "rapport": "Fait", "dateFin": "pas une date"})


def test_rejeu_sans_doublon_et_mise_a_jour(base):
    for _ in range(3):
        base.enregistrer_interventions([intervention()])
    assert len(base.lister()) == 1 and len(base.assistant.passages) == 1
    base.enregistrer_interventions([intervention(rapport="Batterie remplacée par une pièce neuve")])
    assert len(base.lister()) == 1 and "pièce neuve" in base.assistant.passages[0].texte


def test_boucle_kafka_sans_broker(base):
    class Message:
        def __init__(self, valeur, erreur=None):
            self._v, self._e = valeur, erreur

        def error(self):
            return self._e

        def value(self):
            return self._v

    boucle = BoucleRetours(base, "inutilise:9092")
    messages = [Message(json.dumps(intervention(5)).encode()), Message(b"pas du json"), Message(None, "erreur"),
                Message(json.dumps(intervention(6, statut="PLANIFIEE")).encode()),
                Message(json.dumps(intervention(5)).encode())]  # même intervention rejouée
    assert boucle.traiter(messages) == 2
    assert [d["source"] for d in base.lister()] == ["Intervention #5"]
    assert boucle.traiter([]) == 0


def test_les_retours_du_porteur_interroge_passent_devant(base):
    base.enregistrer_interventions([intervention(1, "TN-TUN-001", rapport="Batterie remplacée sur site"),
                                    intervention(2, "TN-SOU-001", rapport="Batterie remplacée sur site après panne")])
    r = base.assistant.repondre("Batterie remplacée ?", porteur="TN-SOU-001")
    assert r["sources"][0]["fichier"] == "Intervention #2" and r["sources"][0]["origine"] == "RETOUR_EXPERIENCE"
    assert r["phrasesCles"][0].startswith("Intervention #2")
    r = base.assistant.repondre("Batterie remplacée ?", porteur="TN-TUN-001")
    assert r["sources"][0]["fichier"] == "Intervention #1"


def test_origine_documentation_et_retour_dans_les_sources(base):
    base.ajouter("alertes.md", ALERTES)
    base.enregistrer_interventions([intervention()])
    origines = {s["fichier"]: s["origine"] for s in base.assistant.repondre("Que faire pour la batterie ?", porteur="TN-SOU-001")["sources"]}
    assert origines["alertes.md"] == "DOCUMENTATION" and origines["Intervention #12"] == "RETOUR_EXPERIENCE"


# ----- API : droits et contrats -----
ROLES = ["ADMIN", "OPERATEUR", "DIRECTION", "TECHNICIEN", "RESPONSABLE_FILIALE"]


@pytest.fixture()
def client(base, cle_rsa):
    return TestClient(creer_app(ServiceIA(Historique()), Verificateur(EMETTEUR, AUDIENCE, cle_publique=cle_rsa.public_key()),
                                base=base))


def entetes(jeton):
    return {"Authorization": f"Bearer {jeton}"}


def test_droits_des_documents(client, jeton):
    corps = {"nom": "cablage.md", "contenu": CABLAGE}
    assert client.get("/api/ia/assistant/documents").status_code == 401
    for role in ROLES:
        assert client.get("/api/ia/assistant/documents", headers=entetes(jeton(role))).status_code == \
            (200 if role in ("ADMIN", "OPERATEUR") else 403), role
        if role != "ADMIN":
            assert client.post("/api/ia/assistant/documents", json=corps, headers=entetes(jeton(role))).status_code == 403, role
            assert client.delete("/api/ia/assistant/documents/1", headers=entetes(jeton(role))).status_code == 403, role


def test_cycle_complet_par_l_api(client, jeton):
    admin = entetes(jeton("ADMIN"))
    cree = client.post("/api/ia/assistant/documents", json={"nom": "cablage.md", "contenu": CABLAGE}, headers=admin)
    assert cree.status_code == 201 and cree.json()["source"] == "cablage.md"
    assert client.post("/api/ia/assistant/documents", json={"nom": "cablage.md", "contenu": CABLAGE}, headers=admin).status_code == 409
    assert client.post("/api/ia/assistant/documents", json={"nom": "x.pdf", "contenu": CABLAGE}, headers=admin).status_code == 422
    assert client.post("/api/ia/assistant/documents", json={"nom": "gros.md", "contenu": "a" * 200_001}, headers=admin).status_code == 422
    reponse = client.post("/api/ia/assistant", json={"question": "Comment redémarrer le routeur à distance ?"},
                          headers=entetes(jeton("OPERATEUR"))).json()
    assert reponse["sources"][0]["fichier"] == "cablage.md"
    liste = client.get("/api/ia/assistant/documents", headers=entetes(jeton("OPERATEUR"))).json()
    assert [d["source"] for d in liste] == ["cablage.md"]
    assert client.delete(f"/api/ia/assistant/documents/{cree.json()['id']}", headers=admin).status_code == 204
    assert client.delete(f"/api/ia/assistant/documents/{cree.json()['id']}", headers=admin).status_code == 404
    assert client.get("/api/ia/assistant/documents", headers=admin).json() == []


def test_retours_du_porteur_du_plus_recent_au_plus_ancien(base):
    def a_la_date(identifiant, code, jour, rapport):
        return {**intervention(identifiant, code, rapport=rapport), "dateFin": f"2026-11-{jour:02d}T10:00:00Z"}
    base.enregistrer_interventions([
        a_la_date(1, "TN-BIZ-001", 18, "Batterie remplacée sur site"),
        a_la_date(3, "TN-BIZ-001", 22, "Batterie remplacée, charge revenue à 80 %"),
        a_la_date(2, "TN-BIZ-001", 20, "Batterie remplacée après dégradation"),
        a_la_date(9, "TN-DEMO-001", 21, "Batterie remplacée sur site")])  # autre Porteur, plus récent que #1 et #2
    base.ajouter("alertes.md", ALERTES)
    r = base.assistant.repondre("La batterie de ce Porteur a-t-elle été remplacée ?", porteur="TN-BIZ-001")
    ordre = [s["fichier"] for s in r["sources"]]
    assert ordre[:3] == ["Intervention #3", "Intervention #2", "Intervention #1"]  # récent -> ancien, avant les autres
    assert r["phrasesCles"][0].startswith("Intervention #3") and r["phrasesCles"][1].startswith("Intervention #2")
