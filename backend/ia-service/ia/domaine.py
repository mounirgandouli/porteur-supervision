"""Constantes métier partagées par les modèles (sans dépendance à Kafka ni à FastAPI).

Les caractéristiques des types de Porteurs sont celles du simulateur (simulator/.../modele/TypePorteur.java) :
à garder alignées.
"""
import os
from dataclasses import dataclass


@dataclass(frozen=True)
class TypePorteur:
    code: str
    consommation_ecran_w: float
    capacite_batterie_wh: float
    puissance_solaire_crete_w: float
    avec_ecran: bool

    @property
    def consommation_reference_w(self) -> float:
        """Ordre de grandeur de la consommation : électronique (20 W) + écran à pleine luminosité."""
        return 20 + (self.consommation_ecran_w if self.avec_ecran else 10)


TYPES = {
    "A": TypePorteur("A", 180, 3000, 1500, True),
    "B": TypePorteur("B", 140, 2600, 1200, True),
    "C": TypePorteur("C", 90, 2000, 850, True),
    "D": TypePorteur("D", 35, 1200, 300, False),
}


def type_porteur(code: str | None) -> TypePorteur:
    return TYPES.get((code or "B").upper(), TYPES["B"])


# Seuil de la règle « Batterie faible » (alert-service) : l'autonomie est le temps avant de passer dessous.
SEUIL_BATTERIE_FAIBLE_PCT = 20.0
# En dessous, l'écran s'éteint normalement (mode survie du simulateur).
SEUIL_MODE_SURVIE_PCT = 10.0
# Seuils de l'alerte préventive : les mêmes que alert-service (ReglePreventive), par la même configuration.
# Source unique : les variables IA_SEUIL_AUTONOMIE_H et IA_SEUIL_RISQUE du .env, lues aussi par alert-service.
SEUIL_AUTONOMIE_DEFAUT_H = 3.0
SEUIL_RISQUE_DEFAUT = 70


def lire_seuils_preventifs(env=None) -> tuple[float, int]:
    """(autonomie en heures, risque sur 100) depuis l'environnement ; valeur invalide : démarrage refusé."""
    env = os.environ if env is None else env
    try:
        autonomie = float(env.get("IA_SEUIL_AUTONOMIE_H", SEUIL_AUTONOMIE_DEFAUT_H))
        risque = int(env.get("IA_SEUIL_RISQUE", SEUIL_RISQUE_DEFAUT))
    except ValueError as e:
        raise ValueError(f"IA_SEUIL_AUTONOMIE_H / IA_SEUIL_RISQUE illisibles : {e}") from e
    if autonomie <= 0 or not 10 < risque <= 100:
        raise ValueError(f"Seuils préventifs invalides : autonomie {autonomie} h, risque {risque}")
    return autonomie, risque


SEUIL_AUTONOMIE_H, SEUIL_RISQUE = lire_seuils_preventifs()
# Seuils d'attention des recommandations (en dessous de l'alerte : inspecter sans alerter).
SEUIL_RISQUE_ATTENTION = 40
SEUIL_AUTONOMIE_ATTENTION_H = 6.0
# Autonomie plafonnée : au-delà, « plus de 24 h ».
AUTONOMIE_MAX_H = 24.0
# Horizon du risque de panne et fenêtre des historiques (heures simulées).
HORIZON_RISQUE_H = 1.0
FENETRE_HISTORIQUE_H = 24.0
# Tendance de la charge calculée sur 30 minutes simulées.
FENETRE_TENDANCE_H = 0.5

# Pannes du topic « pannes » (simulateur). Une panne « cible » est ce que le risque cherche à anticiper.
PANNES_CIBLES = {"BATTERIE", "ECRAN", "RESEAU", "BATTERIE_FAIBLE"}
# Pannes visibles dans les mesures : étiquettes de la détection d'anomalies.
PANNES_ANOMALIES = {"BATTERIE", "ECRAN", "CAPTEURS_METEO"}
# Une dégradation lente devient visible (surconsommation) après quelques heures simulées.
DELAI_VISIBILITE_DEGRADATION_H = 3.0

# Métrique en cause d'une anomalie (ia-service) → métrique d'alerte (alert-service), qui décide du routage par filiale :
# batterie et énergie → SPH_AIR et AXGEN, écran → TPUB, débit → AEROLINK, température → ANEO.
METRIQUE_ALERTE = {
    "BATTERIE": "BATTERIE_PCT",
    "CONSOMMATION": "BATTERIE_PCT",
    "PRODUCTION": "BATTERIE_PCT",
    "ECRAN": "ECRAN_ACTIF",
    "DEBIT": "DEBIT_MBPS",
    "TEMPERATURE": "TEMPERATURE_C",
}
# Panne la plus fréquente dans les 24 h → métrique d'alerte, quand le risque n'a pas d'anomalie pour l'expliquer.
METRIQUE_ALERTE_PANNE = {
    "BATTERIE": "BATTERIE_PCT",
    "BATTERIE_FAIBLE": "BATTERIE_PCT",
    "DEGRADATION_BATTERIE": "BATTERIE_PCT",
    "ECRAN": "ECRAN_ACTIF",
    "RESEAU": "DEBIT_MBPS",
    # capteurs météo anormaux (démonstration) : visibles dans la température, donc routés vers ANEO
    "CAPTEURS_METEO": "TEMPERATURE_C",
}

LIBELLES_METRIQUES = {
    "CONSOMMATION": "consommation",
    "PRODUCTION": "production",
    "DEBIT": "débit",
    "TEMPERATURE": "température",
    "ECRAN": "écran",
    "BATTERIE": "batterie",
}


def est_jour(heure: float) -> bool:
    """Même définition que le simulateur : le soleil produit entre 6 h et 18 h."""
    return 6 <= heure % 24 < 18


def periode(heure: float) -> str:
    return "jour" if est_jour(heure) else "nuit"


def heure_decimale(hhmm: str | None) -> float | None:
    """« 14:30 » → 14.5 ; None si le format est inconnu."""
    if not hhmm or ":" not in hhmm:
        return None
    try:
        h, m = hhmm.split(":", 1)
        valeur = int(h) + int(m[:2]) / 60
    except ValueError:
        return None
    return valeur if 0 <= valeur < 24 else None
