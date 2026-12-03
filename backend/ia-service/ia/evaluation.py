"""Partitions indépendantes et purge des issues futures ; aucune normale n'est apprise ici."""
import numpy as np
import pandas as pd

from .domaine import FENETRE_HISTORIQUE_H


def borner_issues(periode):
    resultat = periode.copy()
    fins = resultat.groupby("code")["tsim"].transform("max")
    for cible, fin in (("autonomie_vraie", "fin_autonomie"), ("panne_1h", "fin_risque")):
        resultat.loc[resultat[fin] > fins, cible] = np.nan
    return resultat


def separer(jeu, protocole):
    if protocole == "chronologique":
        # Le temps réel aligne les Porteurs en fonctionnement ; tsim aligne l'amorçage synthétique.
        axe = "t" if "t" in jeu and jeu["t"].notna().all() else "tsim"
        frontiere = jeu[axe].quantile(.75)
        apprentissage = borner_issues(jeu[jeu[axe] < frontiere])
        test = jeu[jeu[axe] >= frontiere].copy()
        # Embargo de 24 h simulées : les compteurs historiques du test ne recouvrent pas l'apprentissage.
        debuts = test.groupby("code")["tsim"].transform("min")
        test = borner_issues(test[test["tsim"] >= debuts + FENETRE_HISTORIQUE_H])
    else:
        codes = sorted(jeu["code"].unique())
        exclus = set(codes[-max(1, int(np.ceil(len(codes) * .25))):])
        apprentissage = borner_issues(jeu[~jeu["code"].isin(exclus)])
        test = borner_issues(jeu[jeu["code"].isin(exclus)])
    return apprentissage, test


def decrire(jeu):
    def bornes(colonne):
        if jeu.empty or colonne not in jeu:
            return None
        valeurs = jeu[colonne].dropna()  # colonne entièrement vide (lignes synthétiques sans horodatage réel) : pas de bornes
        return [float(valeurs.min()), float(valeurs.max())] if len(valeurs) else None
    return {"lignes": len(jeu), "porteurs": int(jeu["code"].nunique()),
            "codes": sorted(jeu["code"].unique().tolist()), "periodeSimuleeH": bornes("tsim"),
            "periodeReelleEpochS": bornes("t"),
            "anomalies": int(jeu["anomalie_vraie"].sum()),
            "evenementsPanne": int(jeu["evenements_panne"].sum()),
            "autonomiesObservables": int(jeu["autonomie_vraie"].notna().sum()),
            "risquesObservables": int(jeu["panne_1h"].notna().sum()),
            "fenetresAvecPanne": int(jeu["panne_1h"].sum())}


def raison_insuffisance(apprentissage, test):
    if len(apprentissage) < 40 or len(test) < 20:
        return "Volumes insuffisants après séparation et embargo (40 lignes d'apprentissage, 20 de test minimum)."
    for nom, periode in (("apprentissage", apprentissage), ("test", test)):
        if periode["anomalie_vraie"].nunique() < 2:
            return f"Anomalies : exemples normaux et anormaux requis en {nom}."
        if periode["panne_1h"].dropna().nunique() < 2:
            return f"Risque : fenêtres observables avec et sans panne requises en {nom}."
        if len(periode[(periode.batterie >= 20) & periode.autonomie_vraie.notna()]) < 10:
            return f"Autonomie : moins de dix issues observables en {nom}."
    return None
