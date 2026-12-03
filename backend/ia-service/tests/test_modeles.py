"""Les trois modèles : évaluation, scénarios typiques et explications en français."""
import pandas as pd

from ia import caracteristiques, synthese
from ia.domaine import AUTONOMIE_MAX_H


def ligne(type_="A", heure=2.0, batterie=70.0, production=40.0, consommation=110.0, debit=60.0, temperature=15.0,
          ecran=True, tendance=-2.0, alertes=0, pannes=0, mode_economie=False):
    df = pd.DataFrame([{"code": "TN-TST-001", "type": type_, "tsim": 10.0, "heure": heure, "batterie": batterie,
                        "production": production, "consommation": consommation, "debit": debit,
                        "temperature": temperature, "ecran": ecran, "mode_economie": mode_economie,
                        "tendance": tendance, "alertes_24h": alertes, "pannes_24h": pannes}])
    return caracteristiques.completer(df)


def test_l_entrainement_est_evalue_sur_un_jeu_de_test(modeles):
    evaluations = modeles.metriques["evaluations"]
    assert {e["protocole"] for e in evaluations} == {"chronologique", "porteurs_exclus"}
    for e in evaluations:
        assert e["statut"] == "disponible", e
        m = e["metriques"]
        for cle in ("precision", "rappel", "f1"):
            assert 0 <= m["anomalies"][cle] <= 1 and 0 <= m["risque"][cle] <= 1
        assert m["autonomie"]["mae_h"] >= 0 and m["autonomie"]["mae_lineaire_h"] >= 0
    assert modeles.entraine_le is not None
    resume = modeles.resume()
    assert resume["importances"]["autonomie"][0]["importance"] >= resume["importances"]["autonomie"][-1]["importance"]
    assert {i["variable"] for i in resume["importances"]["risque"]} == set(caracteristiques.VARIABLES_RISQUE)


def test_une_consommation_anormale_de_nuit_est_expliquee(modeles):
    normale = modeles.normales[("CONSOMMATION", "A", "nuit")][0]
    p = modeles.predire(ligne(consommation=normale * 2.3))[0]
    assert p["anomalie"] is True
    assert p["metriqueEnCause"] == "CONSOMMATION"
    assert p["metriqueAlerte"] == "BATTERIE_PCT", "énergie : routée vers SPH_AIR et AXGEN"
    assert "Consommation 2,3 fois supérieure à la normale de nuit" in p["anomalieExplication"]


def test_un_fonctionnement_normal_n_est_pas_une_anomalie(modeles):
    normale = modeles.normales[("CONSOMMATION", "A", "nuit")][0]
    p = modeles.predire(ligne(consommation=normale, production=modeles.normales[("PRODUCTION", "A", "nuit")][0],
                              debit=modeles.normales[("DEBIT", "A", "nuit")][0]))[0]
    assert p["anomalie"] is False
    assert p["metriqueEnCause"] is None
    assert p["risque"] < 50


def test_un_ecran_eteint_en_journee_met_l_ecran_en_cause(modeles):
    p = modeles.predire(ligne(heure=13.0, production=900, consommation=40, temperature=26, ecran=False))[0]
    assert p["anomalie"] is True
    assert p["metriqueEnCause"] == "ECRAN"
    assert p["metriqueAlerte"] == "ECRAN_ACTIF", "écran : routée vers TPUB"
    assert "écran éteint" in p["anomalieExplication"].lower()


def test_le_mode_economie_n_est_pas_une_anomalie_de_consommation(modeles):
    normale = modeles.normales[("CONSOMMATION", "A", "jour")][0]
    p = modeles.predire(ligne(heure=13.0, production=900, consommation=normale * 0.45, temperature=26,
                              mode_economie=True))[0]
    assert p["metriqueEnCause"] != "CONSOMMATION"


def test_l_autonomie_baisse_avec_la_degradation_lente_de_la_batterie(modeles):
    m, p, a = synthese.generer(nb_porteurs=4, jours=2, proba_panne=0, proba_degradation=0.03, graine=11)
    jeu = caracteristiques.calculer(m, p, a)
    code = p[p["panne"] == "DEGRADATION_BATTERIE"]["code"].iloc[0]
    debut = p[(p["panne"] == "DEGRADATION_BATTERIE") & (p["code"] == code)]["tsim"].iloc[0]
    serie = jeu[(jeu["code"] == code) & (jeu["tsim"] >= debut)]
    serie = serie[serie.index <= serie[serie["batterie"] < 20].index[0]]
    predictions = modeles.predire(serie)
    autonomies = [x["autonomieH"] for x in predictions]
    assert autonomies[0] > 6, "au début de la dégradation, la batterie tient encore longtemps"
    # avant de passer sous 20 %, l'autonomie prévue est passée sous 3 h : l'alerte préventive précède « Batterie faible »
    avant_20 = [x for x, b in zip(predictions, serie["batterie"]) if b >= 20]
    assert any(x["autonomieH"] < 3 for x in avant_20), autonomies
    assert predictions[-1]["autonomieH"] == 0
    assert max(x["risque"] for x in predictions) > predictions[0]["risque"] + 10, "le risque monte avant la panne"
    explication = next(x for x in avant_20 if x["autonomieH"] < 3)["autonomieExplication"]
    assert explication.startswith("Autonomie prévue : ") and "avant de passer sous 20 %" in explication
    assert "baisse" in explication


def test_l_autonomie_est_bornee(modeles):
    p = modeles.predire(ligne(heure=12.0, batterie=100, production=1400, consommation=120, temperature=26,
                              tendance=5))[0]
    assert 0 <= p["autonomieH"] <= AUTONOMIE_MAX_H
    assert modeles.predire(ligne(batterie=12))[0]["autonomieH"] == 0


def test_le_rappel_est_donne_par_type_de_panne(modeles):
    risque = modeles.metriques["evaluations"][0]
    evals = [e for e in modeles.metriques["evaluations"] if e["metriques"]]
    assert evals, "au moins une évaluation disponible"
    for e in evals:
        par_type = e["metriques"]["risque"]["par_type_panne"]
        assert isinstance(par_type, dict)
        for detail in par_type.values():
            assert detail["fenetres_test"] > 0 and 0 <= detail["rappel"] <= 1


def test_bornes_d_une_colonne_entierement_vide_sont_absentes_et_non_nan():
    """Lignes synthétiques sans horodatage réel (colonne « t » vide) : pas de [NaN, NaN] dans la description."""
    import numpy as np
    import pandas as pd
    from ia.evaluation import decrire
    jeu = pd.DataFrame({"code": ["A", "B"], "tsim": [1.0, 2.0], "t": [np.nan, np.nan], "anomalie_vraie": [0, 1],
                        "evenements_panne": [0, 0], "autonomie_vraie": [1.0, np.nan], "panne_1h": [0, 1]})
    description = decrire(jeu)
    assert description["periodeReelleEpochS"] is None and description["periodeSimuleeH"] == [1.0, 2.0]
