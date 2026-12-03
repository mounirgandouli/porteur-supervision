"""Les seuils de l'alerte préventive viennent de IA_SEUIL_RISQUE et IA_SEUIL_AUTONOMIE_H, comme dans alert-service."""
import importlib

import pytest

from ia import domaine


def test_valeurs_par_defaut_identiques_a_alert_service():
    assert domaine.lire_seuils_preventifs({}) == (3.0, 70)


def test_lecture_des_deux_variables_d_environnement():
    assert domaine.lire_seuils_preventifs({"IA_SEUIL_RISQUE": "55", "IA_SEUIL_AUTONOMIE_H": "7.5"}) == (7.5, 55)


@pytest.mark.parametrize("env", [{"IA_SEUIL_RISQUE": "abc"}, {"IA_SEUIL_AUTONOMIE_H": "x"},
                                 {"IA_SEUIL_RISQUE": "101"}, {"IA_SEUIL_AUTONOMIE_H": "0"}])
def test_une_valeur_invalide_refuse_le_demarrage(env):
    with pytest.raises(ValueError):
        domaine.lire_seuils_preventifs(env)


def test_les_constantes_du_module_viennent_de_l_environnement(monkeypatch):
    monkeypatch.setenv("IA_SEUIL_RISQUE", "55")
    monkeypatch.setenv("IA_SEUIL_AUTONOMIE_H", "7")
    try:
        importlib.reload(domaine)
        assert (domaine.SEUIL_AUTONOMIE_H, domaine.SEUIL_RISQUE) == (7.0, 55)
    finally:
        monkeypatch.undo()
        importlib.reload(domaine)
    assert (domaine.SEUIL_AUTONOMIE_H, domaine.SEUIL_RISQUE) == (3.0, 70)


def test_la_metrique_d_alerte_suit_le_seuil_d_autonomie_configure(monkeypatch):
    from ia.service import ServiceIA
    monkeypatch.setattr(domaine, "SEUIL_AUTONOMIE_H", 8.0)
    p = {"autonomieH": 7.0, "metriqueEnCause": "DEBIT"}
    assert ServiceIA._metrique_alerte(p, []) == "BATTERIE_PCT"
    monkeypatch.setattr(domaine, "SEUIL_AUTONOMIE_H", 3.0)
    assert ServiceIA._metrique_alerte(p, []) == "DEBIT_MBPS"


def test_les_capteurs_meteo_sont_routes_vers_la_temperature():
    """CAPTEURS_METEO (panne de démonstration) est une étiquette d'anomalie connue de l'IA, routée vers ANEO."""
    from ia.service import ServiceIA
    assert "CAPTEURS_METEO" in domaine.PANNES_ANOMALIES
    p = {"autonomieH": 20.0, "metriqueEnCause": None}
    assert ServiceIA._metrique_alerte(p, [(0.0, "CAPTEURS_METEO")]) == "TEMPERATURE_C"
