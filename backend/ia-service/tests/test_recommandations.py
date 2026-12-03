from ia.recommandations import recommander


def test_anomalie_expliquee_declenche_une_inspection_et_garde_le_choix_humain():
    r = recommander({"fraicheur": "ACTUELLE", "risque": 45, "autonomieH": 10, "batteriePct": 70,
                     "anomalie": True, "anomalieExplication": "Consommation supérieure à la normale",
                     "metriqueEnCause": "CONSOMMATION", "pannes24h": 0})
    assert r["niveau"] == "MOYEN"
    assert r["action"] == "INSPECTER"
    assert "Consommation supérieure à la normale" in r["facteurs"]
    assert r["decisionHumaine"] is True


def test_mesure_perimee_ne_recoit_pas_un_faux_niveau_de_risque():
    r = recommander({"fraicheur": "PERIMEE", "risque": 90})
    assert r["niveau"] == "INDETERMINE"
    assert r["action"] == "ACTUALISER_MESURES"


def test_risque_eleve_propose_de_planifier_sans_creer_d_intervention():
    r = recommander({"fraicheur": "ACTUELLE", "risque": 75, "autonomieH": 8, "batteriePct": 50,
                     "anomalie": False, "pannes24h": 0})
    assert r["niveau"] == "ELEVE"
    assert r["action"] == "PLANIFIER_INTERVENTION"
    assert r["decisionHumaine"] is True


def test_valeurs_absentes_ou_nulles_ne_plantent_pas_et_ne_sont_pas_inventees():
    r = recommander({"fraicheur": "ACTUELLE", "risque": None, "autonomieH": None, "batteriePct": None,
                     "pannes24h": None})
    assert r["niveau"] == "FAIBLE"
    assert r["action"] == "SURVEILLER"
    assert recommander({"fraicheur": "ACTUELLE"})["niveau"] == "FAIBLE"


def test_les_seuils_sont_ceux_de_l_alerte_preventive():
    from ia.domaine import SEUIL_AUTONOMIE_H, SEUIL_RISQUE
    base = {"fraicheur": "ACTUELLE", "batteriePct": 60, "anomalie": False}
    assert recommander({**base, "risque": SEUIL_RISQUE + 1, "autonomieH": 24})["niveau"] == "ELEVE"
    assert recommander({**base, "risque": SEUIL_RISQUE, "autonomieH": 24})["niveau"] == "MOYEN",         "pile sur le seuil : pas d'alerte préventive, donc pas de niveau élevé"
    assert recommander({**base, "risque": 0, "autonomieH": SEUIL_AUTONOMIE_H - 0.1})["niveau"] == "ELEVE"
    assert recommander({**base, "risque": 0, "autonomieH": SEUIL_AUTONOMIE_H})["niveau"] == "MOYEN"


def test_un_risque_moyen_dit_pourquoi_aucune_alerte_n_est_ouverte():
    r = recommander({"fraicheur": "ACTUELLE", "risque": 50, "autonomieH": 24, "batteriePct": 60})
    assert r["niveau"] == "MOYEN"
    assert any("sans alerte" in f for f in r["facteurs"])


def test_les_recommandations_suivent_les_seuils_configures(monkeypatch):
    from ia import domaine
    monkeypatch.setattr(domaine, "SEUIL_RISQUE", 55)
    monkeypatch.setattr(domaine, "SEUIL_AUTONOMIE_H", 8.0)
    base = {"fraicheur": "ACTUELLE", "batteriePct": 60, "anomalie": False}
    assert recommander({**base, "risque": 56, "autonomieH": 24})["niveau"] == "ELEVE"
    assert recommander({**base, "risque": 0, "autonomieH": 7.9})["niveau"] == "ELEVE"
    assert recommander({**base, "risque": 0, "autonomieH": 8.0})["niveau"] == "FAIBLE"         or recommander({**base, "risque": 0, "autonomieH": 8.0})["niveau"] == "MOYEN"
