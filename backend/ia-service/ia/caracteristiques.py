"""Variables des modèles et étiquettes, calculées de la même façon pour l'entraînement et pour la prédiction en direct.

Entrées (DataFrames, temps « tsim » en heures simulées, croissant par Porteur) :
- mesures : code, type, tsim, heure, batterie, production, consommation, debit, temperature, ecran, mode_economie
- pannes  : code, tsim, panne, etat (DEBUT / FIN) — topic « pannes » du simulateur
- alertes : code, tsim, metrique — ouvertures d'alertes des règles (les alertes préventives sont exclues)
"""
import numpy as np
import pandas as pd

from .domaine import (AUTONOMIE_MAX_H, DELAI_VISIBILITE_DEGRADATION_H, FENETRE_HISTORIQUE_H, FENETRE_TENDANCE_H,
                      HORIZON_RISQUE_H, PANNES_ANOMALIES, PANNES_CIBLES, SEUIL_BATTERIE_FAIBLE_PCT,
                      SEUIL_MODE_SURVIE_PCT, TYPES)

VARIABLES_ANOMALIE = ["conso_rel", "prod_rel", "debit", "temperature", "heure_sin", "heure_cos", "ecran_eteint",
                      "mode_economie"]
VARIABLES_AUTONOMIE = ["batterie", "tendance", "autonomie_tendance", "consommation", "production", "heure_sin",
                       "heure_cos", "type_A", "type_B", "type_C", "type_D"]
VARIABLES_RISQUE = ["score_anomalie", "autonomie_prevue", "alertes_24h", "pannes_24h"]

LIBELLES_VARIABLES = {
    "conso_rel": "Consommation", "prod_rel": "Production", "debit": "Débit", "temperature": "Température",
    "heure_sin": "Heure simulée (sin)", "heure_cos": "Heure simulée (cos)", "ecran_eteint": "Écran éteint", "mode_economie": "Mode économie",
    "batterie": "Charge", "tendance": "Tendance de la charge (30 min)",
    "autonomie_tendance": "Charge ÷ tendance (temps avant 20 % au rythme actuel)", "consommation": "Consommation",
    "production": "Production", "type_A": "Type A", "type_B": "Type B", "type_C": "Type C", "type_D": "Type D",
    "score_anomalie": "Score d'anomalie", "autonomie_prevue": "Autonomie prévue", "alertes_24h": "Alertes (24 h)",
    "pannes_24h": "Pannes (24 h)",
}

COLONNES_MESURES = ["code", "type", "tsim", "heure", "batterie", "production", "consommation", "debit",
                    "temperature", "ecran", "mode_economie"]


def _intervalles(pannes: pd.DataFrame, noms: set, decalage: dict | None = None) -> list:
    """[(debut, fin)] des pannes nommées ; une panne sans fin dure encore."""
    resultat = []
    ouvertes = {}
    for ligne in pannes.itertuples(index=False):
        if ligne.panne not in noms:
            continue
        if ligne.etat == "DEBUT":
            ouvertes.setdefault(ligne.panne, ligne.tsim + (decalage or {}).get(ligne.panne, 0.0))
        elif ligne.panne in ouvertes:
            resultat.append((ouvertes.pop(ligne.panne), ligne.tsim))
    resultat.extend((debut, np.inf) for debut in ouvertes.values())
    return resultat


def _par_porteur(mesures: pd.DataFrame, pannes: pd.DataFrame, alertes: pd.DataFrame, etiquettes: bool) -> pd.DataFrame:
    m = mesures.sort_values("tsim").reset_index(drop=True)
    ts = m["tsim"].to_numpy(dtype=float)
    b = m["batterie"].to_numpy(dtype=float)
    n = len(m)

    # tendance de la charge sur 30 min simulées (points de % par heure)
    idx = np.searchsorted(ts, ts - FENETRE_TENDANCE_H, side="right") - 1
    ref = np.where(idx >= 0, idx, 0)
    duree = ts - ts[ref]
    tendance = np.where(duree >= 0.15, (b - b[ref]) / np.maximum(duree, 1e-9), 0.0)
    m["tendance"] = np.round(tendance, 3)

    p = pannes.sort_values("tsim") if len(pannes) else pannes
    debuts = p[(p["etat"] == "DEBUT") & p["panne"].isin(PANNES_CIBLES)]["tsim"].to_numpy(dtype=float) \
        if len(p) else np.array([])
    noms_debuts = (p[(p["etat"] == "DEBUT") & p["panne"].isin(PANNES_CIBLES)]["panne"].to_numpy(dtype=object)
                   if len(p) else np.array([], dtype=object))
    a = np.sort(alertes["tsim"].to_numpy(dtype=float)) if len(alertes) else np.array([])
    m["pannes_24h"] = np.searchsorted(debuts, ts, side="right") - np.searchsorted(debuts, ts - FENETRE_HISTORIQUE_H,
                                                                                  side="right")
    m["alertes_24h"] = np.searchsorted(a, ts, side="right") - np.searchsorted(a, ts - FENETRE_HISTORIQUE_H,
                                                                              side="right")
    if not etiquettes:
        return m

    # anomalie réelle : panne visible dans les mesures en cours (dégradation : après quelques heures)
    vraie = np.zeros(n, dtype=bool)
    if len(p):
        for debut, fin in _intervalles(p, PANNES_ANOMALIES | {"DEGRADATION_BATTERIE"},
                                       {"DEGRADATION_BATTERIE": DELAI_VISIBILITE_DEGRADATION_H}):
            vraie |= (ts >= debut) & (ts < fin)
    m["anomalie_vraie"] = vraie.astype(int)

    # autonomie réelle : heures avant la prochaine mesure sous 20 % ; inconnue si l'historique s'arrête avant
    sous = np.flatnonzero(b < SEUIL_BATTERIE_FAIBLE_PCT)
    autonomie = np.full(n, np.nan)
    if len(sous):
        pos = np.searchsorted(sous, np.arange(n), side="right")
        trouve = pos < len(sous)
        autonomie[trouve] = ts[sous[pos[trouve]]] - ts[trouve]
    fin_historique = ts[-1] if n else 0.0
    autonomie = np.where(np.isnan(autonomie) & (fin_historique - ts >= AUTONOMIE_MAX_H), AUTONOMIE_MAX_H, autonomie)
    autonomie = np.where(b < SEUIL_BATTERIE_FAIBLE_PCT, 0.0, np.minimum(autonomie, AUTONOMIE_MAX_H))
    m["autonomie_vraie"] = autonomie
    m["fin_autonomie"] = ts + autonomie

    # panne (début) dans l'heure simulée qui suit
    delai = np.full(n, np.inf)
    type_panne = np.full(n, "", dtype=object)
    if len(debuts):
        prochain = np.searchsorted(debuts, ts, side="right")
        trouve = prochain < len(debuts)
        delai[trouve] = debuts[prochain[trouve]] - ts[trouve]
        type_panne[trouve] = noms_debuts[prochain[trouve]]
    # Type de la prochaine panne cible, renseigné seulement quand elle tombe dans l'heure (métriques par type de panne).
    m["type_panne_1h"] = np.where(delai <= HORIZON_RISQUE_H, type_panne, "")
    # Une absence de futur n'est jamais une étiquette négative.
    m["fin_risque"] = ts + HORIZON_RISQUE_H
    m["panne_1h"] = np.where(ts + HORIZON_RISQUE_H <= fin_historique,
                             (delai <= HORIZON_RISQUE_H).astype(float), np.nan)
    # Un silence de plus d'une heure simulée rend les issues traversant ce trou inconnues.
    for avant, apres in zip(ts[:-1], ts[1:]):
        if apres - avant > HORIZON_RISQUE_H:
            for cible, fin in (("autonomie_vraie", "fin_autonomie"), ("panne_1h", "fin_risque")):
                m.loc[(ts <= avant) & (m[fin] > avant), cible] = np.nan
    precedents = np.r_[ts[0] - 1e-9, ts[:-1]]
    m["evenements_panne"] = np.searchsorted(debuts, ts, side="right") - np.searchsorted(debuts, precedents, side="right")
    return m


def calculer(mesures: pd.DataFrame, pannes: pd.DataFrame | None = None, alertes: pd.DataFrame | None = None,
             etiquettes: bool = True) -> pd.DataFrame:
    """Variables (et étiquettes si demandé) pour toutes les mesures, Porteur par Porteur."""
    pannes = pannes if pannes is not None else pd.DataFrame(columns=["code", "tsim", "panne", "etat"])
    alertes = alertes if alertes is not None else pd.DataFrame(columns=["code", "tsim", "metrique"])
    morceaux = []
    for code, groupe in mesures.groupby("code", sort=False):
        morceaux.append(_par_porteur(groupe, pannes[pannes["code"] == code], alertes[alertes["code"] == code],
                                     etiquettes))
    if not morceaux:
        return pd.DataFrame()
    df = pd.concat(morceaux, ignore_index=True)
    return completer(df)


def completer(df: pd.DataFrame) -> pd.DataFrame:
    """Variables dérivées sans historique : relatives au type, heure cyclique, écran éteint anormalement."""
    types = df["type"].fillna("B").str.upper()
    reference = types.map(lambda t: TYPES.get(t, TYPES["B"]).consommation_reference_w)
    crete = types.map(lambda t: TYPES.get(t, TYPES["B"]).puissance_solaire_crete_w)
    avec_ecran = types.map(lambda t: TYPES.get(t, TYPES["B"]).avec_ecran)
    # variable dérivée de la charge et de sa tendance : heures avant 20 % si la baisse continue au même rythme
    t = df["tendance"].to_numpy(dtype=float)
    df["autonomie_tendance"] = np.where(
        t < -0.1, np.clip((df["batterie"].to_numpy(dtype=float) - SEUIL_BATTERIE_FAIBLE_PCT) / -np.minimum(t, -0.1),
                          0, AUTONOMIE_MAX_H), AUTONOMIE_MAX_H)
    df["conso_rel"] = df["consommation"] / reference
    df["prod_rel"] = df["production"] / crete
    angle = 2 * np.pi * df["heure"].astype(float) / 24
    df["heure_sin"] = np.sin(angle)
    df["heure_cos"] = np.cos(angle)
    df["mode_economie"] = df["mode_economie"].fillna(False).astype(int) if "mode_economie" in df else 0
    df["ecran_eteint"] = (avec_ecran & ~df["ecran"].astype(bool) & (df["batterie"] > SEUIL_MODE_SURVIE_PCT)).astype(int)
    for t in TYPES:
        df[f"type_{t}"] = (types == t).astype(int)
    return df
