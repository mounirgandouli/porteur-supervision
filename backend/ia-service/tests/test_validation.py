"""Frontières des périodes, censure des issues et fraîcheur sans attente réelle."""
from datetime import timedelta
import numpy as np
from ia import caracteristiques
from ia.evaluation import separer, raison_insuffisance
from ia.fraicheur import actualiser
from ia.service import ServiceIA
from test_service import DEPART, mesure


def test_separation_chronologique_purge_les_issues_et_embargo(jeu_amorcage):
    apprentissage, test = separer(jeu_amorcage, "chronologique")
    assert apprentissage.tsim.max() < test.tsim.min()
    assert test.tsim.min() - apprentissage.tsim.max() >= 24
    for _, groupe in apprentissage.groupby("code"):
        assert (groupe.loc[groupe.autonomie_vraie.notna(), "fin_autonomie"] <= groupe.tsim.max()).all()
        assert (groupe.loc[groupe.panne_1h.notna(), "fin_risque"] <= groupe.tsim.max()).all()


def test_porteurs_exclus_et_insuffisance(jeu_amorcage):
    apprentissage, test = separer(jeu_amorcage, "porteurs_exclus")
    assert set(apprentissage.code).isdisjoint(set(test.code))
    assert raison_insuffisance(apprentissage.head(2), test)


def test_fin_historique_et_silences_ne_sont_pas_des_absences_de_panne(jeu_amorcage):
    serie = jeu_amorcage[jeu_amorcage.code == jeu_amorcage.code.iloc[0]].head(10)
    brut = serie[caracteristiques.COLONNES_MESURES].copy()
    jeu = caracteristiques.calculer(brut)
    assert np.isnan(jeu.panne_1h.iloc[-1])
    assert np.isnan(jeu.autonomie_vraie.iloc[-1]) or jeu.batterie.iloc[-1] < 20
    brut.loc[brut.index[5:], "tsim"] += 5
    jeu = caracteristiques.calculer(brut)
    assert np.isnan(jeu.panne_1h.iloc[4])


def test_limite_de_validite_et_dates_absentes_ou_futures():
    p = {"horodatage": DEPART.isoformat(), "calculeeLe": (DEPART + timedelta(seconds=50)).isoformat()}
    assert actualiser(p, DEPART + timedelta(seconds=60), 60)["fraicheur"] == "ACTUELLE"
    assert actualiser(p, DEPART + timedelta(seconds=60, microseconds=1), 60)["fraicheur"] == "PERIMEE"
    assert actualiser(p, DEPART - timedelta(seconds=1), 60)["fraicheur"] == "PERIMEE"
    assert actualiser({}, DEPART, 60)["fraicheur"] == "PERIMEE"


def test_api_actualise_age_sans_mesure_et_ne_publie_pas_le_passe(modeles):
    maintenant = [DEPART]
    publications = []
    service = ServiceIA(horloge=lambda: maintenant[0], publier=lambda *args: publications.append(args))
    service.modeles = modeles
    service.traiter_mesures([mesure("TN-TST-001", 0, 70)])
    assert len(publications) == 1
    maintenant[0] += timedelta(seconds=61)
    assert service.porteur("TN-TST-001")["fraicheur"] == "PERIMEE"
    assert service.risques()[0]["fraicheur"] == "PERIMEE"
    service.predire("TN-TST-001")
    assert len(publications) == 1
    assert service.porteur("TN-TST-001")["ancienneteSecondes"] == 61


def test_un_second_entrainement_simultane_est_refuse_en_409():
    from ia.service import EntrainementEnCours, ServiceIA
    service = ServiceIA()
    service._verrou_entrainement.acquire()  # entraînement en cours
    try:
        try:
            service.entrainer("MANUEL")
            assert False, "doit être refusé"
        except EntrainementEnCours:
            pass
    finally:
        service._verrou_entrainement.release()


def test_sous_le_plancher_les_lignes_reelles_ne_sont_pas_melangees():
    import pandas as pd
    from ia.service import ServiceIA

    from ia.historique import Historique as HistoriqueReel

    class Historique(HistoriqueReel):
        def jeux(self, *a, **k):
            return pd.DataFrame({"x": [1]}), pd.DataFrame(), pd.DataFrame()

    s = ServiceIA(lignes_reelles_min=300)
    s.historique = Historique()
    s._jeu_amorcage = pd.DataFrame()
    import ia.service as module
    original = module.caracteristiques.calculer
    module.caracteristiques.calculer = lambda *a, **k: pd.DataFrame({"x": range(10)})
    capture = {}
    original_entrainer = module.Modeles.entrainer

    class Faux:
        metriques = {"evaluations": []}
        def resume(self): return {}
    def faux(jeu, graine, source):
        capture["source"] = source
        return Faux()
    module.Modeles.entrainer = staticmethod(faux)
    try:
        s.entrainer("MANUEL")
    finally:
        module.caracteristiques.calculer = original
        module.Modeles.entrainer = original_entrainer
    assert "simulation en fonctionnement" not in capture["source"]
    raisons = [e["raison"] for e in s.modeles.metriques["evaluations"]]
    assert raisons and all("Moins de 300 lignes" in r for r in raisons)
