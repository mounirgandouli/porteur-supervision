"""Historique glissant par Porteur, alimenté par les topics Kafka (mesures, pannes, alertes, parc).

Les mesures portent une heure simulée (HH:mm) : le temps simulé cumulé (« tsim », en heures) est reconstruit Porteur
par Porteur, et l'accélération (heures simulées par heure réelle) est estimée pour situer pannes et alertes, qui n'ont
qu'un horodatage réel.
"""
import statistics
import threading
from collections import defaultdict, deque
from datetime import datetime

import numpy as np
import pandas as pd

from .caracteristiques import COLONNES_MESURES
from .domaine import FENETRE_HISTORIQUE_H, FENETRE_TENDANCE_H, heure_decimale

STATUTS_SANS_PREDICTION = {"EN_MAINTENANCE", "RETIRE"}


def instant(texte) -> float | None:
    """ISO-8601 (« 2026-10-29T12:00:00.123456789Z ») → secondes depuis l'époque."""
    if not texte:
        return None
    if isinstance(texte, (int, float)):
        return float(texte)
    t = str(texte).replace("Z", "+00:00")
    try:
        date = datetime.fromisoformat(t)
        return date.timestamp() if date.tzinfo is not None else None
    except (ValueError, OverflowError):
        return None


class Historique:

    def __init__(self, taille_par_porteur: int = 3000, acceleration_defaut: float = 288.0):
        self._verrou = threading.RLock()
        self._taille = taille_par_porteur
        self._acceleration_defaut = acceleration_defaut
        self._mesures: dict[str, deque] = {}
        self._pannes: dict[str, list] = defaultdict(list)       # (t, panne, etat)
        self._alertes: dict[str, dict] = defaultdict(dict)      # id -> (t, metrique)
        self._statuts: dict[str, str] = {}
        self._ratios = deque(maxlen=500)

    # ------------------------------------------------------------------ alimentation

    def ajouter_mesure(self, m: dict) -> dict | None:
        """Mesure du topic « mesures » (MesureDiffusee) ; None si illisible ou plus ancienne que la précédente."""
        code = m.get("porteurCode")
        t = instant(m.get("horodatage"))
        heure = heure_decimale(m.get("heureSimulee"))
        if not code or t is None or heure is None:
            return None
        with self._verrou:
            serie = self._mesures.setdefault(code, deque(maxlen=self._taille))
            tsim = 0.0
            if serie:
                precedente = serie[-1]
                dt = t - precedente["t"]
                if dt <= 0:
                    return None
                acc = self.acceleration()
                dsim = (heure - precedente["heure"]) % 24
                if dt * acc / 3600 > 20:  # long silence : l'heure a pu faire plusieurs tours
                    dsim = dt * acc / 3600
                elif dsim > 0:
                    ratio = dsim * 3600 / dt
                    if 1 <= ratio <= 10000:
                        self._ratios.append(ratio)
                tsim = precedente["tsim"] + dsim
            mesure = {
                "code": code, "type": (m.get("type") or "B"), "ville": m.get("ville"), "t": t, "tsim": tsim,
                "heure": heure, "heureSimulee": m.get("heureSimulee"), "horodatage": m.get("horodatage"),
                "batterie": float(m.get("batteriePct") or 0),
                "production": float(m.get("productionSolaireW") or 0) + float(m.get("productionEolienneW") or 0),
                "consommation": float(m.get("consommationW") or 0), "debit": float(m.get("debitMbps") or 0),
                "temperature": float(m.get("temperatureC") or 0), "ecran": bool(m.get("ecranActif")),
                "mode_economie": bool(m.get("modeEconomie")),
            }
            serie.append(mesure)
            return mesure

    def ajouter_panne(self, e: dict) -> bool:
        code, t = e.get("porteurCode"), instant(e.get("horodatage"))
        if not code or t is None or e.get("etat") not in ("DEBUT", "FIN") or not e.get("panne"):
            return False
        with self._verrou:
            liste = self._pannes[code]
            evenement = (t, e["panne"], e["etat"])
            if evenement not in liste[-20:]:
                liste.append(evenement)
                liste.sort(key=lambda x: x[0])
                del liste[:-500]
        return True

    def ajouter_alerte(self, a: dict) -> bool:
        """Alerte d'une règle (topic « alertes ») ; les alertes préventives de l'IA ne sont pas comptées."""
        if a.get("type") == "PREDICTION" or a.get("id") is None or not a.get("porteurCode"):
            return False
        t = instant(a.get("ouverteAt"))
        if t is None:
            return False
        with self._verrou:
            alertes = self._alertes[a["porteurCode"]]
            alertes[a["id"]] = (t, a.get("metrique"))
            if len(alertes) > 500:
                for cle in sorted(alertes, key=lambda k: alertes[k][0])[:-500]:
                    del alertes[cle]
        return True

    def appliquer_parc(self, e: dict):
        code = e.get("porteurCode")
        if not code:
            return
        with self._verrou:
            if e.get("type") == "SUPPRESSION":
                self._statuts.pop(code, None)
            elif e.get("porteur") and e["porteur"].get("statut"):
                self._statuts[code] = e["porteur"]["statut"]

    # ------------------------------------------------------------------ lecture

    def acceleration(self) -> float:
        with self._verrou:
            return statistics.median(self._ratios) if len(self._ratios) >= 5 else self._acceleration_defaut

    def statut(self, code: str) -> str | None:
        return self._statuts.get(code)

    def prediction_autorisee(self, code: str) -> bool:
        """Pas de prédiction pour un Porteur en maintenance ou retiré."""
        return self._statuts.get(code) not in STATUTS_SANS_PREDICTION

    def derniere_mesure(self, code: str) -> dict | None:
        with self._verrou:
            serie = self._mesures.get(code)
            return serie[-1] if serie else None

    def codes(self) -> list:
        with self._verrou:
            return list(self._mesures)

    def nombre_mesures(self) -> int:
        with self._verrou:
            return sum(len(s) for s in self._mesures.values())

    def pannes_recentes(self, code: str, t: float, fenetre_h: float = FENETRE_HISTORIQUE_H) -> list:
        """Débuts de pannes dans la fenêtre (heures simulées) avant t : [(t, panne)]."""
        limite = t - fenetre_h * 3600 / self.acceleration()
        with self._verrou:
            return [(x, p) for x, p, etat in self._pannes.get(code, []) if etat == "DEBUT" and limite < x <= t]

    def _tsim(self, code: str, temps: list) -> list:
        """Instants réels → temps simulé du Porteur (interpolé sur ses mesures, prolongé par l'accélération)."""
        serie = self._mesures.get(code)
        if not serie:
            return []
        t = np.array([x["t"] for x in serie])
        ts = np.array([x["tsim"] for x in serie])
        acc = self.acceleration()
        resultat = []
        for x in temps:
            if x < t[0]:
                resultat.append(ts[0] - (t[0] - x) * acc / 3600)
            elif x > t[-1]:
                resultat.append(ts[-1] + (x - t[-1]) * acc / 3600)
            else:
                resultat.append(float(np.interp(x, t, ts)))
        return resultat

    def jeux(self, codes: list | None = None, fenetre_h: float | None = None):
        """(mesures, pannes, alertes) en DataFrames au format de caracteristiques.calculer.

        fenetre_h : ne garder que les dernières heures simulées de chaque Porteur (prédiction en direct).
        """
        lignes, pannes, alertes = [], [], []
        with self._verrou:
            for code in (codes if codes is not None else list(self._mesures)):
                serie = self._mesures.get(code)
                if not serie:
                    continue
                dernier = serie[-1]["tsim"]
                debut = dernier - fenetre_h if fenetre_h is not None else -np.inf
                lignes.extend(x for x in serie if x["tsim"] >= debut)
                evts = self._pannes.get(code, [])
                for (t, panne, etat), ts in zip(evts, self._tsim(code, [e[0] for e in evts])):
                    if ts >= debut - FENETRE_HISTORIQUE_H:
                        pannes.append((code, ts, panne, etat))
                alertes_code = list(self._alertes.get(code, {}).values())
                for (t, metrique), ts in zip(alertes_code, self._tsim(code, [a[0] for a in alertes_code])):
                    if ts >= debut - FENETRE_HISTORIQUE_H:
                        alertes.append((code, ts, metrique))
        mesures = pd.DataFrame(lignes, columns=COLONNES_MESURES + ["ville", "t", "heureSimulee", "horodatage"]) \
            if lignes else pd.DataFrame(columns=COLONNES_MESURES)
        return (mesures,
                pd.DataFrame(pannes, columns=["code", "tsim", "panne", "etat"]),
                pd.DataFrame(alertes, columns=["code", "tsim", "metrique"]))

    def fenetre_prediction(self) -> float:
        """Assez d'historique pour la tendance sur 30 min."""
        return FENETRE_TENDANCE_H * 3
