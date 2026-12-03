"""Jeu d'amorçage : historique synthétique produit avec la même physique que le simulateur (PorteurVirtuel.java).

Au premier démarrage, le topic « pannes » est vide : les modèles sont d'abord entraînés sur ce jeu, avec des étiquettes
exactes (le générateur, comme le simulateur, sait quand une panne a lieu), puis réentraînés périodiquement sur
l'historique réel complété par ce jeu. Le temps est en heures simulées.
"""
import math
import random

import pandas as pd

from .domaine import SEUIL_BATTERIE_FAIBLE_PCT, SEUIL_MODE_SURVIE_PCT, TYPES

PAS_INTEGRATION_MAX_S = 300
VITESSE_DEGRADATION_PAR_HEURE = 0.15
PERTE_STOCKAGE_MAX = 0.85
SURCONSOMMATION_MAX = 0.8


def _facteur_jour(heure: float) -> float:
    if heure < 6 or heure > 18:
        return 0.0
    return math.sin(math.pi * (heure - 6) / 12)


def _activite(heure: float) -> float:
    if heure < 7 or heure > 23:
        return 0.05
    return 0.3 + 0.7 * math.sin(math.pi * (heure - 7) / 16)


AFFLUENCE = {"A": 1.4, "B": 1.0, "C": 0.8, "D": 0.3}


class _Porteur:
    def __init__(self, code: str, type_code: str, r: random.Random):
        self.code = code
        self.t = TYPES[type_code]
        self.energie = self.t.capacite_batterie_wh * r.uniform(0.35, 0.95)
        self.nebulosite = r.random() * 0.4
        self.vent = 5 + r.random() * 25
        self.utilisateurs = float(r.randint(0, 9))
        self.panne = None
        self.ticks_panne = 0
        self.degradation_en_cours = False
        self.degradation = 0.0
        self.mode_economie = r.random() < 0.15

    def batterie(self) -> float:
        return self.energie / self.t.capacite_batterie_wh * 100

    def pannes_en_cours(self) -> set:
        p = set()
        if self.panne:
            p.add(self.panne)
        if self.degradation_en_cours:
            p.add("DEGRADATION_BATTERIE")
        if self.batterie() < SEUIL_BATTERIE_FAIBLE_PCT:
            p.add("BATTERIE_FAIBLE")
        return p


def generer(nb_porteurs: int = 24, jours: float = 12, pas_min: float = 24, graine: int = 2026,
            proba_panne: float = 0.006, proba_degradation: float = 0.0008):
    """Retourne (mesures, pannes, alertes) en DataFrames, temps « tsim » en heures simulées.

    - mesures : code, type, tsim, heure, batterie, production, consommation, debit, temperature, ecran,
                mode_economie
    - pannes  : code, tsim, panne, etat (DEBUT / FIN)
    - alertes : code, tsim, metrique (ouvertures, comme les règles par défaut du service Alertes)
    """
    r = random.Random(graine)
    types = ["A", "B", "C", "D"]
    porteurs = [_Porteur(f"SYN-{i:03d}", types[i % 4], r) for i in range(nb_porteurs)]
    dt = pas_min * 60.0
    nb_pas = int(jours * 24 * 60 / pas_min)
    mesures, pannes, alertes = [], [], []
    precedentes = {p.code: set() for p in porteurs}
    conditions = {p.code: set() for p in porteurs}
    heure0 = 8.0

    for k in range(1, nb_pas + 1):
        tsim = k * dt / 3600
        heure = (heure0 + tsim) % 24
        for p in porteurs:
            # pannes passagères (comme le simulateur) et dégradations lentes réparées par une intervention
            if p.panne:
                p.ticks_panne -= 1
                if p.ticks_panne <= 0:
                    p.panne = None
            elif r.random() < proba_panne:
                p.panne = r.choice(["BATTERIE", "ECRAN", "RESEAU"] if p.t.avec_ecran else ["BATTERIE", "RESEAU"])
                p.ticks_panne = 8 + r.randint(0, 16)
            if not p.degradation_en_cours and r.random() < proba_degradation:
                p.degradation_en_cours, p.degradation = True, 0.0
            elif p.degradation_en_cours and p.batterie() < 15 and r.random() < 0.25:
                p.degradation_en_cours, p.degradation = False, 0.0
                p.energie = p.t.capacite_batterie_wh * 0.8  # batterie remplacée
            if p.degradation_en_cours:
                p.degradation = min(1.0, p.degradation + VITESSE_DEGRADATION_PAR_HEURE * dt / 3600)

            echelle = math.sqrt(dt / 300)
            p.nebulosite = min(0.8, max(0.0, p.nebulosite + r.gauss(0, 0.05 * echelle)))
            p.vent = min(70.0, max(0.0, p.vent + r.gauss(0, 3 * echelle)))
            cible = AFFLUENCE[p.t.code] * (3 + 45 * _activite(heure))
            p.utilisateurs = max(0.0, p.utilisateurs + (cible - p.utilisateurs) * (1 - math.exp(-dt / 840))
                                 + r.gauss(0, 2))
            n = round(p.utilisateurs)

            nb_sous = max(1, math.ceil(dt / PAS_INTEGRATION_MAX_S))
            dts = dt / nb_sous
            eolien = min(250.0, 0.002 * p.vent ** 3)
            solaire = conso = 0.0
            ecran = False
            for i in range(1, nb_sous + 1):
                h = (heure - dt / 3600 + i * dts / 3600) % 24
                jour = _facteur_jour(h)
                solaire = p.t.puissance_solaire_crete_w * jour * (1 - p.nebulosite)
                ecran = p.t.avec_ecran and p.panne != "ECRAN" and p.batterie() > SEUIL_MODE_SURVIE_PCT
                conso = (20 + n * 0.4) * (0.8 if p.mode_economie else 1)
                if ecran:
                    lum = 1 if jour > 0 else 0.4
                    conso += p.t.consommation_ecran_w * (min(lum, 0.4) if p.mode_economie else lum)
                if p.panne == "BATTERIE":
                    conso *= 2
                conso *= 1 + SURCONSOMMATION_MAX * p.degradation
                stockee = 0 if p.panne == "BATTERIE" else (solaire + eolien) * (1 - PERTE_STOCKAGE_MAX * p.degradation)
                p.energie = min(p.t.capacite_batterie_wh, max(0.0, p.energie + (stockee - conso) * dts / 3600))

            if p.panne != "RESEAU":
                jour = _facteur_jour(heure)
                debit = max(2.0, 100 - n * 1.2 + r.gauss(0, 5))
                mesures.append((p.code, p.t.code, tsim, heure, round(p.batterie(), 1), round(solaire + eolien, 1),
                                round(conso, 1), round(debit, 1), round(14 + 12 * jour + r.gauss(0, 1), 1), ecran,
                                p.mode_economie))
                # alertes des règles par défaut (ouvertures) : batterie faible / critique, écran éteint, débit faible
                actives = set()
                if p.batterie() < 20:
                    actives.add("BATTERIE_PCT")
                if p.batterie() < 10:
                    actives.add("BATTERIE_CRITIQUE")
                if p.t.avec_ecran and not ecran:
                    actives.add("ECRAN_ACTIF")
                if debit < 5:
                    actives.add("DEBIT_MBPS")
                for m in actives - conditions[p.code]:
                    alertes.append((p.code, tsim, "BATTERIE_PCT" if m == "BATTERIE_CRITIQUE" else m))
                conditions[p.code] = actives

            apres = p.pannes_en_cours()
            for panne in apres - precedentes[p.code]:
                pannes.append((p.code, tsim, panne, "DEBUT"))
            for panne in precedentes[p.code] - apres:
                pannes.append((p.code, tsim, panne, "FIN"))
            precedentes[p.code] = apres

    return (
        pd.DataFrame(mesures, columns=["code", "type", "tsim", "heure", "batterie", "production", "consommation",
                                       "debit", "temperature", "ecran", "mode_economie"]),
        pd.DataFrame(pannes, columns=["code", "tsim", "panne", "etat"]),
        pd.DataFrame(alertes, columns=["code", "tsim", "metrique"]),
    )
