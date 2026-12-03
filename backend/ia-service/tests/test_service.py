"""Service : messages Kafka (JSON des autres services) → historique → prédictions publiées ; entraînements stockés."""
from datetime import datetime, timedelta, timezone

from ia.historique import Historique
from ia.service import ServiceIA
from ia.stockage import Stockage

DEPART = datetime(2026, 10, 30, 10, 0, tzinfo=timezone.utc)


def mesure(code, i, batterie, heure_depart=20.0, consommation=110.0, type_="A"):
    """i-ème envoi : 5 s réelles et 24 min simulées (accélération x288) après le précédent."""
    heure = (heure_depart + i * 0.4) % 24
    return {"porteurCode": code, "type": type_, "ville": "Tunis", "latitude": 36.8, "longitude": 10.1,
            "horodatage": (DEPART + timedelta(seconds=5 * i)).isoformat().replace("+00:00", "Z"),
            "recueA": None, "heureSimulee": f"{int(heure):02d}:{int(round(heure % 1 * 60)) % 60:02d}",
            "batteriePct": batterie, "productionSolaireW": 0.0, "productionEolienneW": 30.0,
            "consommationW": consommation, "utilisateursWifi": 10, "debitMbps": 80.0, "ecranActif": True,
            "temperatureC": 15.0, "humiditePct": 70.0, "ventKmh": 20.0, "modeEconomie": False,
            "contenuEcran": "campagne-standard"}


def instant(i):
    return (DEPART + timedelta(seconds=5 * i)).isoformat().replace("+00:00", "Z")


def nouveau_service(modeles, publiees):
    s = ServiceIA(Historique(), publier=lambda cle, p: publiees.append((cle, p)),
                  horloge=lambda: DEPART + timedelta(seconds=65), validite_s=120)
    s.modeles = modeles
    return s


def test_une_batterie_qui_se_vide_fait_baisser_l_autonomie_publiee(modeles):
    publiees = []
    s = nouveau_service(modeles, publiees)
    for i in range(14):
        s.traiter_mesures([mesure("TN-TUN-001", i, 80 - 4 * i, consommation=110 + 15 * i)])
    assert len(publiees) == 14 and all(cle == "TN-TUN-001" for cle, _ in publiees)
    premiere, derniere = publiees[1][1], publiees[-1][1]
    assert derniere["autonomieH"] < premiere["autonomieH"]
    assert derniere["batteriePct"] == 28
    assert derniere["metriqueAlerte"] == "BATTERIE_PCT"
    for champ in ("risque", "risqueExplication", "autonomieExplication", "explication", "scoreAnomalie",
                  "heureSimulee", "modeleEntraineLe"):
        assert champ in derniere
    assert derniere["maintenance"]["niveau"] in {"FAIBLE", "MOYEN", "ELEVE"}
    assert derniere["maintenance"]["decisionHumaine"] is True
    assert 280 < s.historique.acceleration() < 300, "accélération estimée à partir des heures simulées"


def test_pas_de_prediction_en_maintenance_ni_a_la_relecture(modeles):
    publiees = []
    s = nouveau_service(modeles, publiees)
    s.traiter_mesures([mesure("TN-TUN-002", i, 70) for i in range(3)], predire=False)
    assert publiees == [], "relecture de l'historique au démarrage : aucune prédiction"
    s.traiter_mesures([mesure("TN-TUN-002", 3, 70)])
    assert len(publiees) == 1 and s.risques()[0]["porteurCode"] == "TN-TUN-002"
    s.traiter_parc({"type": "MAINTENANCE_DEBUT", "porteurCode": "TN-TUN-002", "horodatage": instant(4),
                    "porteur": {"code": "TN-TUN-002", "type": "A", "statut": "EN_MAINTENANCE"}})
    s.traiter_mesures([mesure("TN-TUN-002", 5, 70)])
    assert len(publiees) == 1, "Porteur en maintenance : ignoré"
    assert s.risques() == [] and s.porteur("TN-TUN-002") is None


def test_recommandation_devient_indeterminee_quand_la_prediction_expire(modeles):
    maintenant = [DEPART + timedelta(seconds=5)]
    s = ServiceIA(Historique(), horloge=lambda: maintenant[0], validite_s=10)
    s.modeles = modeles
    s.traiter_mesures([mesure("TN-TST-009", 0, 75)])
    assert s.porteur("TN-TST-009")["maintenance"]["niveau"] in {"FAIBLE", "MOYEN", "ELEVE"}
    maintenant[0] += timedelta(seconds=11)
    p = s.porteur("TN-TST-009")
    assert p["fraicheur"] == "PERIMEE"
    assert p["maintenance"]["niveau"] == "INDETERMINE"
    assert p["maintenance"]["action"] == "ACTUALISER_MESURES"


def test_pannes_et_alertes_comptent_mais_pas_les_alertes_preventives(modeles):
    s = nouveau_service(modeles, [])
    s.traiter_mesures([mesure("TN-SOU-001", i, 70) for i in range(4)], predire=False)
    s.traiter_panne({"porteurCode": "TN-SOU-001", "panne": "ECRAN", "etat": "DEBUT", "horodatage": instant(2),
                     "heureSimulee": "21:00", "batteriePct": 70})
    s.traiter_alerte({"type": "NOUVELLE", "alerte": {"id": 7, "porteurCode": "TN-SOU-001", "metrique": "ECRAN_ACTIF",
                                                     "type": "REGLE", "ouverteAt": instant(2)}})
    s.traiter_alerte({"type": "NOUVELLE", "alerte": {"id": 8, "porteurCode": "TN-SOU-001", "metrique": "BATTERIE_PCT",
                                                     "type": "PREDICTION", "ouverteAt": instant(3)}})
    p = s.traiter_mesures([mesure("TN-SOU-001", 4, 70)])[0]
    assert p["pannes24h"] == 1 and p["alertes24h"] == 1
    assert p["pannesRecentes"] == ["ECRAN"]


def test_anomalies_recentes_regroupees(modeles):
    s = nouveau_service(modeles, [])
    normale = modeles.normales[("CONSOMMATION", "A", "nuit")][0]
    s.traiter_mesures([mesure("TN-BIZ-001", 0, 70, heure_depart=1.0, consommation=normale)])
    for i in range(1, 4):
        s.traiter_mesures([mesure("TN-BIZ-001", i, 70, heure_depart=1.0, consommation=normale * 2.5)])
    fiche = s.porteur("TN-BIZ-001")
    assert fiche["anomalie"] is True
    assert len(fiche["anomaliesRecentes"]) == 1
    anomalie = fiche["anomaliesRecentes"][0]
    assert anomalie["metrique"] == "CONSOMMATION" and anomalie["mesures"] == 3 and anomalie["enCours"]
    assert "fois supérieure à la normale de nuit" in anomalie["explication"]


def test_l_entrainement_est_stocke_et_recharge():
    stockage = Stockage("sqlite://")
    s = ServiceIA(Historique(), stockage, jours_synthetiques=3, porteurs_synthetiques=8)
    s.demarrer()
    etat = s.etat_modeles()
    assert etat["entraineLe"] and etat["source"].startswith("synthétique")
    assert etat["historique"][0]["declencheur"] == "DEMARRAGE"
    assert "f1" in etat["metriques"]["anomalies"] and "mae_h" in etat["metriques"]["autonomie"]
    relance = ServiceIA(Historique(), stockage)
    relance.demarrer()
    assert relance.modeles.entraine_le == s.modeles.entraine_le, "rechargé sans réentraîner"
    assert len(stockage.historique()) == 1
