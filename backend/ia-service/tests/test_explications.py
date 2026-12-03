from ia import explications


def test_nombres_au_format_francais():
    assert explications.nombre(2.34) == "2,3"
    assert explications.nombre(12.0) == "12"
    assert explications.nombre(1250) == "1 250"


def test_ecarts_lisibles():
    assert explications.ecart("CONSOMMATION", 414, 180, "nuit") == \
        "consommation 2,3 fois supérieure à la normale de nuit (414 W au lieu de 180 W)"
    assert explications.ecart("DEBIT", 3, 12.3, "jour") == \
        "débit 4,1 fois inférieur à la normale de jour (3 Mbps au lieu de 12,3 Mbps)"
    assert explications.ecart("TEMPERATURE", 41.2, 28.2, "jour") == \
        "température de 41,2 °C, 13 °C au-dessus de la normale de jour (28,2 °C)"
    assert "quasi nulle de nuit" in explications.ecart("PRODUCTION", 120, 0, "nuit")


def test_autonomie_en_mots():
    assert explications.texte_autonomie(0.5) == "30 min"
    assert explications.texte_autonomie(2.4) == "2,4 h"
    assert explications.texte_autonomie(24) == "plus de 24 h"


def test_risque_sans_facteur_aggravant():
    texte = explications.expliquer_risque(4, {"score_anomalie": 0.3, "autonomie_prevue": 20, "batterie": 80,
                                              "pannes_24h": 0, "alertes_24h": 0},
                                          [("autonomie_prevue", 0.6), ("score_anomalie", 0.3)], None, 0.5)
    assert texte == "Risque de panne dans l'heure : 4/100 — aucun signe de panne, fonctionnement normal."


def test_risque_cite_les_facteurs_par_importance():
    texte = explications.expliquer_risque(82, {"score_anomalie": 0.7, "autonomie_prevue": 1.2, "batterie": 30,
                                               "pannes_24h": 2, "alertes_24h": 1},
                                          [("autonomie_prevue", 0.6), ("score_anomalie", 0.3), ("pannes_24h", 0.05),
                                           ("alertes_24h", 0.05)], "consommation 1,8 fois supérieure", 0.5)
    assert texte == ("Risque de panne dans l'heure : 82/100 — autonomie prévue de 1,2 h, anomalie : consommation "
                     "1,8 fois supérieure, 2 pannes sur les dernières 24 h, 1 alerte sur les dernières 24 h.")
