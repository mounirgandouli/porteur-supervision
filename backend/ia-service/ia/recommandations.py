"""Aide à la maintenance déterministe et explicable, à partir des sorties BF8."""
from . import domaine
from .domaine import (SEUIL_AUTONOMIE_ATTENTION_H, SEUIL_BATTERIE_FAIBLE_PCT, SEUIL_MODE_SURVIE_PCT,
                      SEUIL_RISQUE_ATTENTION)


def _nombre(valeur, defaut):
    """Valeur numérique, ou défaut si elle est absente (None) ou illisible : jamais d'exception."""
    try:
        return defaut if valeur is None else float(valeur)
    except (TypeError, ValueError):
        return defaut


def recommander(prediction: dict) -> dict:
    """Propose une action sans déclarer ni prédire avec certitude une panne.

    Niveaux : ELEVE = mêmes seuils que l'alerte préventive (risque ≥ 70, autonomie < 3 h) ou batterie < 10 % ;
    MOYEN = signes d'attention sous ces seuils (risque > 40, autonomie < 6 h, batterie < 20 %, anomalie) :
    inspecter sans qu'aucune alerte ne soit ouverte ; FAIBLE = surveiller."""
    if prediction.get("fraicheur") != "ACTUELLE":
        return {
            "niveau": "INDETERMINE",
            "action": "ACTUALISER_MESURES",
            "domaine": _domaine(prediction),
            "facteurs": ["La dernière mesure est absente ou périmée."],
            "decisionHumaine": True,
            "limites": "Aucune recommandation de risque n'est fiable sans télémétrie récente.",
        }

    facteurs = []
    risque = int(_nombre(prediction.get("risque"), 0))
    autonomie = _nombre(prediction.get("autonomieH"), None)   # None : autonomie inconnue, jamais inventée
    batterie = _nombre(prediction.get("batteriePct"), None)
    if prediction.get("anomalie") and prediction.get("anomalieExplication"):
        facteurs.append(prediction["anomalieExplication"])
    if autonomie is not None and autonomie < SEUIL_AUTONOMIE_ATTENTION_H:
        facteurs.append(f"autonomie estimée à {autonomie:g} h avant le seuil de {SEUIL_BATTERIE_FAIBLE_PCT:g} %")
    if batterie is not None and batterie < SEUIL_BATTERIE_FAIBLE_PCT:
        facteurs.append(f"batterie mesurée à {batterie:g} %")
    if risque > SEUIL_RISQUE_ATTENTION:
        facteurs.append(f"score BF8 de panne dans l'heure : {risque}/100 (non calibré)"
                        + ("" if risque > domaine.SEUIL_RISQUE else
                           f" ; sous le seuil d'alerte préventive ({domaine.SEUIL_RISQUE}), à inspecter sans alerte"))
    pannes = int(_nombre(prediction.get("pannes24h"), 0))
    if pannes:
        facteurs.append(f"{pannes} panne(s) simulée(s) observée(s) dans les dernières 24 h")

    critique = (risque > domaine.SEUIL_RISQUE
                or (autonomie is not None and autonomie < domaine.SEUIL_AUTONOMIE_H)
                or (batterie is not None and batterie < SEUIL_MODE_SURVIE_PCT))
    attention = (risque > SEUIL_RISQUE_ATTENTION
                 or (autonomie is not None and autonomie < SEUIL_AUTONOMIE_ATTENTION_H)
                 or (batterie is not None and batterie < SEUIL_BATTERIE_FAIBLE_PCT)
                 or bool(prediction.get("anomalie")))
    if critique:
        niveau, action = "ELEVE", "PLANIFIER_INTERVENTION"
    elif attention:
        niveau, action = "MOYEN", "INSPECTER"
    else:
        niveau, action = "FAIBLE", "SURVEILLER"

    return {
        "niveau": niveau,
        "action": action,
        "domaine": _domaine(prediction),
        "facteurs": facteurs or ["Aucun facteur de dégradation notable détecté dans les données récentes."],
        "decisionHumaine": True,
        "limites": "Aide indicative fondée sur BF8 et les mesures simulées disponibles ; le score de risque n'est pas calibré et n'établit pas une causalité. Vérifier le Porteur avant toute intervention.",
    }


def _domaine(prediction: dict) -> str:
    metrique = prediction.get("metriqueEnCause")
    if metrique == "ECRAN":
        return "ECRAN"
    if metrique in ("DEBIT",):
        return "RESEAU"
    if metrique in ("TEMPERATURE",):
        return "METEO"
    return "ENERGIE"
