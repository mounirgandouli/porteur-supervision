"""Assistant documentaire : découpage, recherche, génération Gemini simulée, mode dégradé, secrets et droits."""
import pytest
from fastapi.testclient import TestClient

from ia.api import creer_app
from ia.assistant import PAS_DE_REPONSE, Assistant, _phrases, charger_corpus, contient_secret, decouper, exclu
from ia.historique import Historique
from ia.securite import Verificateur
from ia.service import ServiceIA

from conftest import AUDIENCE, EMETTEUR

ALERTES = """# Alertes

Introduction générale sur les alertes.

## Batterie

Une alerte « Batterie faible » s'ouvre quand la charge de la batterie passe sous 20 %.
Sous 10 %, l'alerte « Batterie critique » s'ajoute et la sévérité devient critique.

## Écran

L'écran du Porteur doit être allumé de jour ; sinon une alerte d'écran éteint est ouverte pour TPUB.
"""
INCIDENTS = """# Incidents

## Clôture

Un incident résolu se clôture seul 24 heures après sa résolution si la panne n'est pas revenue.
"""


@pytest.fixture()
def corpus(tmp_path):
    (tmp_path / "alertes.md").write_text(ALERTES, encoding="utf-8")
    (tmp_path / "incidents.md").write_text(INCIDENTS, encoding="utf-8")
    return tmp_path


def assistant(corpus, **kw):
    return Assistant(charger_corpus(corpus), **kw)


def test_decoupage_par_section_avec_fichier_et_titre():
    passages = decouper("alertes.md", ALERTES)
    assert [(p.fichier, p.section) for p in passages] == [
        ("alertes.md", "Alertes"), ("alertes.md", "Batterie"), ("alertes.md", "Écran")]
    assert "sous 20 %" in passages[1].texte


def test_decoupage_recolle_les_lignes_coupees_et_ignore_le_code():
    md = "# T\n\nUne phrase coupée\nsur deux lignes.\n\n```\nsecret_code()\n```\n"
    assert decouper("a.md", md)[0].texte == "Une phrase coupée sur deux lignes."


def test_la_bonne_section_remonte(corpus):
    a = assistant(corpus)
    r = a.repondre("Que faire quand la batterie est à 15 % ?")
    assert r["mode"] == "extraits"
    assert r["sources"][0]["section"] == "Batterie" and r["sources"][0]["fichier"] == "alertes.md"
    assert r["phrasesCles"] and "batterie" in r["reponse"].lower()
    r = a.repondre("Comment clôturer un incident ?")
    assert r["sources"][0]["fichier"] == "incidents.md"


def test_hors_sujet_repond_je_ne_sais_pas(corpus):
    r = assistant(corpus).repondre("Quelle est la recette du couscous ?")
    assert r["reponse"] == PAS_DE_REPONSE and r["sources"] == [] and r["mode"] == "extraits"


def test_generation_gemini_simulee(corpus):
    appels = []

    def faux(question, passages, contexte):
        appels.append((question, [p.section for p in passages], contexte))
        return "Sous 20 %, une alerte « Batterie faible » s'ouvre [1]."
    r = assistant(corpus, cle_api="cle-de-test", appel_gemini=faux).repondre("batterie faible ?", "TN-001 : x")
    assert r["mode"] == "genere" and "[1]" in r["reponse"] and r["sources"]
    assert appels[0][1][0] == "Batterie" and appels[0][2] == "TN-001 : x"


def test_gemini_qui_ne_sait_pas_ne_renvoie_pas_de_sources(corpus):
    r = assistant(corpus, cle_api="k", appel_gemini=lambda *a: PAS_DE_REPONSE).repondre("batterie faible ?")
    assert r["mode"] == "genere" and r["sources"] == []


@pytest.mark.parametrize("cas", ["sans_cle", "echec", "drapeau"])
def test_mode_degrade_extraits(corpus, cas):
    def en_echec(*a):
        raise TimeoutError("délai dépassé")
    if cas == "sans_cle":
        a = assistant(corpus, appel_gemini=lambda *x: pytest.fail("Gemini ne doit pas être appelé sans clé"))
    elif cas == "echec":
        a = assistant(corpus, cle_api="k", appel_gemini=en_echec)
    else:
        a = assistant(corpus, cle_api="k", panne_externe=True,
                      appel_gemini=lambda *x: pytest.fail("Gemini ne doit pas être appelé"))
    r = a.repondre("alerte batterie faible")
    assert r["mode"] == "extraits" and r["sources"] and r["phrasesCles"]


def test_l_echec_ne_journalise_ni_la_cle_ni_le_detail(corpus, caplog):
    def en_echec(*a):
        raise RuntimeError("https://exemple/?key=SECRET-A-NE-PAS-LOGUER")
    assistant(corpus, cle_api="SECRET-A-NE-PAS-LOGUER", appel_gemini=en_echec).repondre("alerte batterie faible")
    assert "SECRET" not in caplog.text and "RuntimeError" in caplog.text


def test_fichier_avec_secret_exclu_du_corpus(corpus):
    (corpus / "fuite.md").write_text("# Config\n\nbatterie\n\nMOT_DE_PASSE=Abcdef0123456789Abcdef\n", encoding="utf-8")
    (corpus / "rapport-analyse.md").write_text("# Constat\n\nbatterie\n", encoding="utf-8")
    fichiers = {p.fichier for p in charger_corpus(corpus)}
    assert fichiers == {"alertes.md", "incidents.md"}
    assert contient_secret("-----BEGIN PRIVATE KEY-----") and not contient_secret("mot de passe `demo`")


# ----- API : droits et validation -----
ROLES = ["ADMIN", "OPERATEUR", "DIRECTION", "TECHNICIEN", "RESPONSABLE_FILIALE"]


@pytest.fixture()
def client(corpus, cle_rsa):
    service = ServiceIA(Historique())
    return TestClient(creer_app(service, Verificateur(EMETTEUR, AUDIENCE, cle_publique=cle_rsa.public_key()),
                                assistant=assistant(corpus)))


def poster(client, corps, jeton=None):
    return client.post("/api/ia/assistant", json=corps, headers={"Authorization": f"Bearer {jeton}"} if jeton else {})


def test_droits(client, jeton):
    assert poster(client, {"question": "batterie faible ?"}).status_code == 401
    for role in ROLES:
        attendu = 200 if role != "RESPONSABLE_FILIALE" else 403
        assert poster(client, {"question": "batterie faible ?"}, jeton(role)).status_code == attendu, role


def test_forme_de_la_reponse_et_validation(client, jeton):
    r = poster(client, {"question": "batterie faible ?", "codePorteur": "TN-TUN-001"}, jeton("OPERATEUR")).json()
    assert set(r) == {"reponse", "sources", "phrasesCles", "mode"}
    assert set(r["sources"][0]) == {"fichier", "section", "extrait", "origine"}
    for corps in ({"question": ""}, {"question": "ab"}, {"question": "x" * 501}, {"question": "ok ok", "codePorteur": "a b;"}):
        assert poster(client, corps, jeton("ADMIN")).status_code == 422, corps


def test_assistant_absent_503(modeles, cle_rsa, jeton):
    c = TestClient(creer_app(ServiceIA(Historique()), Verificateur(EMETTEUR, AUDIENCE, cle_publique=cle_rsa.public_key())))
    assert poster(c, {"question": "batterie faible ?"}, jeton("ADMIN")).status_code == 503


# ----- qualité des réponses -----
def test_documents_de_test_et_de_demonstration_exclus():
    for nom in ("RECETTE-MANUELLE.md", "tests.md", "demonstrations.md", "AUDIT.md", "rapport-analyse-complet.md"):
        assert exclu(nom), nom
    for nom in ("alertes.md", "incidents.md", "interventions.md", "commandes.md", "parc.md", "api.md"):
        assert not exclu(nom), nom


def test_phrases_completes_sans_mode_operatoire():
    texte = "\n\n".join([
        "Cliquez sur le bouton Démarrer pour lancer la panne.",
        "Démo « Panne batterie » sur un Porteur.",
        "Une alerte « Batterie faible » s'ouvre sous 20 %.",
        "et la suite sans majuscule ni point final",
        "Le technicien démarre puis termine l'intervention.",
    ])
    assert _phrases(texte) == ["Une alerte « Batterie faible » s'ouvre sous 20 %.",
                               "Le technicien démarre puis termine l'intervention."]
    assert _phrases("x" * 400 + ".") == []  # jamais tronquée : trop longue = écartée


def test_les_phrases_cles_preferent_les_mots_de_la_question(corpus):
    r = assistant(corpus).repondre("Que se passe-t-il quand la batterie est faible ?")
    assert all(p.endswith((".", "!", "?")) for p in r["phrasesCles"])
    assert "batterie" in r["phrasesCles"][0].lower()


def test_source_trop_faible_non_affichee(corpus):
    (corpus / "charge.md").write_text(
        "# Charge : 500 Porteurs\n\nLa charge de 500 Porteurs pendant 5 minutes mesure le débit de la batterie de test.\n",
        encoding="utf-8")
    r = assistant(corpus).repondre("Que faire quand la batterie est faible ?")
    assert "charge.md" not in {s["fichier"] for s in r["sources"]}
