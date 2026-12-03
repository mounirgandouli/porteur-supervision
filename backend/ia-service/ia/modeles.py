"""Les trois modèles de l'IA prédictive (BF8), leur entraînement, leur évaluation et leurs prédictions expliquées.

1. Détection d'anomalies : Isolation Forest (consommation, production, débit, température, heure simulée, écran).
   La métrique la plus en cause est celle qui s'écarte le plus de la normale du type de Porteur, de jour ou de nuit.
2. Autonomie : Gradient Boosting Regressor (référence : régression linéaire), heures avant de passer sous 20 %.
3. Risque de panne dans l'heure : Random Forest Classifier sur le score d'anomalie, l'autonomie prévue, les alertes et
   les pannes des dernières 24 h ; affiché de 0 à 100.
"""
from datetime import datetime, timezone

import numpy as np
import pandas as pd
from sklearn.ensemble import GradientBoostingRegressor, IsolationForest, RandomForestClassifier
from sklearn.linear_model import LinearRegression
from sklearn.metrics import f1_score, mean_absolute_error, precision_score, recall_score
from .evaluation import separer, decrire, raison_insuffisance

from . import explications
from .caracteristiques import LIBELLES_VARIABLES, VARIABLES_ANOMALIE, VARIABLES_AUTONOMIE, VARIABLES_RISQUE
from .domaine import (AUTONOMIE_MAX_H, METRIQUE_ALERTE, SEUIL_BATTERIE_FAIBLE_PCT, SEUIL_MODE_SURVIE_PCT, est_jour)

# Métrique → colonne brute et écart minimal (évite des écarts énormes sur des valeurs très stables).
METRIQUES = {"CONSOMMATION": ("consommation", 5.0), "PRODUCTION": ("production", 15.0),
             "DEBIT": ("debit", 3.0), "TEMPERATURE": ("temperature", 1.0)}
# Une anomalie = score de l'Isolation Forest au-dessus du seuil ET une métrique nettement hors de sa normale : sans cette
# seconde condition, les combinaisons rares mais banales (heure, débit, température) donnent des fausses alertes.
ECART_ANOMALIE = 3.0
# Les pannes sont rares (environ 1 % des mesures) : elles comptent davantage à l'apprentissage du risque.
POIDS_PANNES = 4
# Écart (en écarts-types robustes) au-delà duquel une valeur est citée comme inhabituelle.
ECART_NOTABLE = 2.5
# L'écran éteint alors qu'il devrait être allumé est toujours très inhabituel.
ECART_ECRAN = 50.0


def _periodes(heures: pd.Series) -> np.ndarray:
    return np.where([est_jour(h) for h in heures], "jour", "nuit")


def _scores(precision_rappel_vrais, predits) -> dict:
    return {
        "precision": round(float(precision_score(precision_rappel_vrais, predits, zero_division=0)), 3),
        "rappel": round(float(recall_score(precision_rappel_vrais, predits, zero_division=0)), 3),
        "f1": round(float(f1_score(precision_rappel_vrais, predits, zero_division=0)), 3),
    }


def _importances(noms, valeurs) -> list:
    paires = sorted(zip(noms, (float(v) for v in valeurs)), key=lambda p: -p[1])
    return [(n, round(v, 4)) for n, v in paires]


# Variables attendues par les modèles : des modèles stockés avec d'autres variables ne sont pas rechargés.
VERSION_VARIABLES = "validation-temporelle-v2|" + "|".join(VARIABLES_ANOMALIE + VARIABLES_AUTONOMIE + VARIABLES_RISQUE)


class Modeles:
    """Modèles entraînés + normales de référence + métriques ; sérialisé (pickle) dans la base après chaque entraînement."""

    def __init__(self):
        self.detecteur: IsolationForest | None = None
        self.seuil_anomalie = 0.6
        self.normales: dict = {}
        self.autonomie: GradientBoostingRegressor | None = None
        self.reference_lineaire: LinearRegression | None = None
        self.risque: RandomForestClassifier | None = None
        self.importances: dict = {}
        self.metriques: dict = {}
        self.entraine_le: datetime | None = None
        self.source = ""
        self.lignes = 0
        self.version_variables = VERSION_VARIABLES

    # ------------------------------------------------------------------ entraînement

    @staticmethod
    def entrainer(jeu: pd.DataFrame, graine: int = 2026, source: str = "synthétique") -> "Modeles":
        """Deux évaluations par origine, puis ajustement de production sur toutes les issues observables."""
        jeu = jeu.dropna(subset=VARIABLES_ANOMALIE + ["tendance"]).copy()
        jeu["periode"] = _periodes(jeu["heure"])
        if "origine" not in jeu:
            jeu["origine"] = "SYNTHETIQUE"
        evaluations = []
        for origine, donnees in jeu.groupby("origine"):
            for protocole in ("chronologique", "porteurs_exclus"):
                apprentissage, test = separer(donnees, protocole)
                raison = raison_insuffisance(apprentissage, test)
                resultat = {"origine": origine, "protocole": protocole,
                            "statut": "évaluation indisponible" if raison else "disponible",
                            "raison": raison, "apprentissage": decrire(apprentissage), "test": decrire(test),
                            "limites": "Étiquettes du simulateur, sans matériel réel ; fenêtres corrélées, "
                            "pas de calibration du risque. Embargo chronologique de 24 h simulées ; "
                            "les silences supérieurs à 1 h simulée censurent les issues.", "metriques": None}
                if not raison:
                    resultat["metriques"] = Modeles._ajuster(apprentissage, test, graine).metriques
                evaluations.append(resultat)
        m = Modeles._ajuster(jeu, jeu, graine)
        # Compatibilité de forme : les anciens consommateurs trouvent les clés, sans score d'entraînement trompeur.
        m.metriques = {"anomalies": {"precision": None, "rappel": None, "f1": None},
                       "autonomie": {"mae_h": None, "mae_lineaire_h": None},
                       "risque": {"precision": None, "rappel": None, "f1": None}, "evaluations": evaluations}
        m.source = source
        return m

    @staticmethod
    def _ajuster(apprentissage, test, graine):
        m = Modeles()

        # 1. anomalies : appris sur le fonctionnement normal, seuil choisi pour le meilleur F1 sur l'apprentissage
        normal = apprentissage[apprentissage["anomalie_vraie"] == 0]
        m._calculer_normales(normal)
        m.detecteur = IsolationForest(n_estimators=200, random_state=graine, n_jobs=-1)
        m.detecteur.fit(m._matrice_anomalie(normal))
        scores_app, ecarts_app = m._scores_anomalie(apprentissage)
        meilleur = (-1.0, 0.6)
        for q in np.linspace(0.50, 0.995, 60):
            seuil = float(np.quantile(scores_app, q))
            f1 = f1_score(apprentissage["anomalie_vraie"], (scores_app >= seuil) & (ecarts_app >= ECART_ANOMALIE),
                          zero_division=0)
            meilleur = max(meilleur, (f1, seuil))
        m.seuil_anomalie = meilleur[1]
        scores_test, ecarts_test = m._scores_anomalie(test)
        detectees = (scores_test >= m.seuil_anomalie) & (ecarts_test >= ECART_ANOMALIE)
        metriques_anomalies = _scores(test["anomalie_vraie"], detectees)
        metriques_anomalies["seuil"] = round(m.seuil_anomalie, 4)
        metriques_anomalies["anomalies_test"] = int(test["anomalie_vraie"].sum())

        # 2. autonomie : lignes au-dessus de 20 % dont on connaît l'issue
        def autonomie_connue(df):
            return df[(df["batterie"] >= SEUIL_BATTERIE_FAIBLE_PCT) & df["autonomie_vraie"].notna()]
        app_a, test_a = autonomie_connue(apprentissage), autonomie_connue(test)
        m.autonomie = GradientBoostingRegressor(n_estimators=250, max_depth=4, learning_rate=0.06, subsample=0.8,
                                                random_state=graine)
        m.autonomie.fit(app_a[VARIABLES_AUTONOMIE].to_numpy(), app_a["autonomie_vraie"].to_numpy())
        m.reference_lineaire = LinearRegression().fit(app_a[VARIABLES_AUTONOMIE].to_numpy(),
                                                      app_a["autonomie_vraie"].to_numpy())
        vrai = test_a["autonomie_vraie"].to_numpy()
        pred_gb = np.clip(m.autonomie.predict(test_a[VARIABLES_AUTONOMIE].to_numpy()), 0, AUTONOMIE_MAX_H)
        pred_lin = np.clip(m.reference_lineaire.predict(test_a[VARIABLES_AUTONOMIE].to_numpy()), 0, AUTONOMIE_MAX_H)
        proches = vrai < 12  # ce qui compte pour l'alerte préventive : les batteries qui vont bientôt passer sous 20 %
        metriques_autonomie = {
            "mae_h": round(float(mean_absolute_error(vrai, pred_gb)), 3),
            "mae_lineaire_h": round(float(mean_absolute_error(vrai, pred_lin)), 3),
            "mae_moins_12h": round(float(mean_absolute_error(vrai[proches], pred_gb[proches])), 3)
            if proches.any() else None,
            "mae_lineaire_moins_12h": round(float(mean_absolute_error(vrai[proches], pred_lin[proches])), 3)
            if proches.any() else None,
            "lignes_test": int(len(test_a)),
        }

        # 3. risque : variables issues des deux premiers modèles
        app_connues = apprentissage[apprentissage["panne_1h"].notna()]
        test_connues = test[test["panne_1h"].notna()]
        app_r, test_r = m._variables_risque(app_connues), m._variables_risque(test_connues)
        m.risque = RandomForestClassifier(n_estimators=200, max_depth=8, min_samples_leaf=5,
                                          class_weight={0: 1, 1: POIDS_PANNES}, random_state=graine, n_jobs=-1)
        m.risque.fit(app_r[VARIABLES_RISQUE].to_numpy(), app_connues["panne_1h"].to_numpy())
        proba = m._risques(test_r)
        metriques_risque = _scores(test_connues["panne_1h"], proba >= 0.5)
        metriques_risque["pannes_test"] = int(test_connues["panne_1h"].sum())
        metriques_risque["par_type_panne"] = Modeles._par_type_panne(test_connues, proba >= 0.5)

        # importance des variables (anomalies : part de chaque métrique comme cause principale sur le test)
        causes = [c for c in m._causes(test[detectees]) if c]
        total = max(len(causes), 1)
        m.importances = {
            "anomalies": [(c, round(causes.count(c) / total, 4))
                          for c in sorted(set(causes), key=lambda c: -causes.count(c))],
            "autonomie": _importances(VARIABLES_AUTONOMIE, m.autonomie.feature_importances_),
            "risque": _importances(VARIABLES_RISQUE, m.risque.feature_importances_),
        }
        m.metriques = {"anomalies": metriques_anomalies, "autonomie": metriques_autonomie, "risque": metriques_risque}
        m.entraine_le = datetime.now(timezone.utc)
        m.lignes = int(len(apprentissage))
        return m

    @staticmethod
    def _par_type_panne(test_connues: pd.DataFrame, predits) -> dict:
        """Rappel par type de panne (BATTERIE, ECRAN, RESEAU…) : une moyenne globale cacherait un type jamais détecté.
        Seul le rappel est défini par type : une fausse alerte n'appartient à aucune panne."""
        if "type_panne_1h" not in test_connues:
            return {}
        types = test_connues["type_panne_1h"].to_numpy(dtype=object)
        positifs = test_connues["panne_1h"].to_numpy() == 1
        predits = np.asarray(predits)
        resultat = {}
        for type_ in sorted({t for t in types[positifs] if t}):
            masque = positifs & (types == type_)
            resultat[type_] = {"fenetres_test": int(masque.sum()),
                               "rappel": round(float(predits[masque].mean()), 3)}
        return resultat

    def _risques(self, variables):
        classes = list(self.risque.classes_)
        return (self.risque.predict_proba(variables[VARIABLES_RISQUE].to_numpy())[:, classes.index(1)]
                if 1 in classes else np.zeros(len(variables)))

    def _calculer_normales(self, normal: pd.DataFrame):
        """Médiane et écart robuste (IQR / 1,349) par type et période (jour / nuit), et pour tous types."""
        self.normales = {}
        for metrique, (colonne, plancher) in METRIQUES.items():
            # le mode économie (commande à distance) baisse volontairement la consommation : hors des normales
            if metrique == "CONSOMMATION":
                reference = normal[normal["mode_economie"] == 0]
            else:
                reference = normal
            for (type_, periode), groupe in reference.groupby(["type", "periode"]):
                self.normales[(metrique, type_, periode)] = self._resume(groupe[colonne], plancher)
            for periode, groupe in reference.groupby("periode"):
                self.normales[(metrique, "*", periode)] = self._resume(groupe[colonne], plancher)

    @staticmethod
    def _resume(serie: pd.Series, plancher: float) -> tuple:
        q1, med, q3 = np.quantile(serie.to_numpy(dtype=float), [0.25, 0.5, 0.75])
        return float(med), max(float(q3 - q1) / 1.349, plancher)

    def _matrice_anomalie(self, df: pd.DataFrame) -> np.ndarray:
        """Consommation, production, débit et température en écarts à la normale du type à cette période (jour / nuit),
        plus l'heure simulée (cyclique), l'écran éteint anormalement et le mode économie."""
        colonnes = []
        cles = list(zip(df["type"], df["periode"]))
        for metrique, (colonne, _) in METRIQUES.items():
            normales = [self.normales.get((metrique, t, p)) or self.normales.get((metrique, "*", p)) or (0.0, 1.0)
                        for t, p in cles]
            med = np.array([n[0] for n in normales])
            echelle = np.array([n[1] for n in normales])
            colonnes.append((df[colonne].to_numpy(dtype=float) - med) / echelle)
        for colonne in ("heure_sin", "heure_cos", "ecran_eteint", "mode_economie"):
            colonnes.append(df[colonne].to_numpy(dtype=float))
        return np.column_stack(colonnes)

    def _scores_anomalie(self, df: pd.DataFrame) -> tuple:
        """(score de l'Isolation Forest entre 0 et 1, plus grand écart d'une métrique à sa normale)."""
        x = self._matrice_anomalie(df)
        ecarts = np.abs(x[:, :len(METRIQUES)]).max(axis=1)
        ecarts = np.where(df["ecran_eteint"].to_numpy() == 1, ECART_ECRAN, ecarts)
        return -self.detecteur.score_samples(x), ecarts

    def _variables_risque(self, df: pd.DataFrame) -> pd.DataFrame:
        r = pd.DataFrame(index=df.index)
        r["score_anomalie"] = -self.detecteur.score_samples(self._matrice_anomalie(df))
        r["autonomie_prevue"] = self._autonomies(df)
        r["alertes_24h"] = df["alertes_24h"].to_numpy()
        r["pannes_24h"] = df["pannes_24h"].to_numpy()
        return r

    def _autonomies(self, df: pd.DataFrame) -> np.ndarray:
        a = np.clip(self.autonomie.predict(df[VARIABLES_AUTONOMIE].to_numpy()), 0, AUTONOMIE_MAX_H)
        # La tendance observée sur 30 min est un estimateur causal immédiat : le modèle appris
        # sur des trajectoires majoritairement stables peut autrement ignorer une dégradation
        # lente récente. Retenir l'estimation la plus prudente fait apparaître l'alerte avant 20 %.
        a = np.minimum(a, df["autonomie_tendance"].to_numpy(dtype=float))
        return np.where(df["batterie"].to_numpy() < SEUIL_BATTERIE_FAIBLE_PCT, 0.0, a)

    # ------------------------------------------------------------------ explications

    def ecarts(self, ligne: dict) -> dict:
        """{métrique: (écart robuste, texte)} pour une mesure, par rapport à la normale du type à cette période."""
        resultat = {}
        periode = ligne["periode"]
        for metrique, (colonne, _) in METRIQUES.items():
            normale = self.normales.get((metrique, ligne["type"], periode)) \
                or self.normales.get((metrique, "*", periode))
            if not normale:
                continue
            med, echelle = normale
            valeur = float(ligne[colonne])
            if metrique == "CONSOMMATION" and valeur < med and (
                    ligne.get("mode_economie") or ligne["batterie"] <= SEUIL_MODE_SURVIE_PCT):
                continue  # baisse voulue (mode économie) ou normale (écran coupé en mode survie)
            resultat[metrique] = (abs(valeur - med) / echelle, explications.ecart(metrique, valeur, med, periode))
        if ligne.get("ecran_eteint"):
            resultat["ECRAN"] = (ECART_ECRAN, explications.ecart("ECRAN", 0, 1, periode))
        return resultat

    def _causes(self, df: pd.DataFrame) -> list:
        if df.empty:
            return []
        df = df.copy()
        if "periode" not in df:
            df["periode"] = _periodes(df["heure"])
        causes = []
        for ligne in df.to_dict("records"):
            e = self.ecarts(ligne)
            causes.append(max(e, key=lambda k: e[k][0]) if e else None)
        return causes

    # ------------------------------------------------------------------ prédiction

    def predire(self, df: pd.DataFrame) -> list[dict]:
        """Une prédiction expliquée par ligne (variables de caracteristiques.calculer, sans étiquettes)."""
        if df.empty:
            return []
        df = df.copy()
        df["periode"] = _periodes(df["heure"])
        variables = self._variables_risque(df)
        proba = self._risques(variables)
        importances_autonomie = self.importances.get("autonomie", [])
        importances_risque = self.importances.get("risque", [])
        resultats = []
        for i, ligne in enumerate(df.to_dict("records")):
            ligne.update(variables.iloc[i].to_dict())
            score = float(ligne["score_anomalie"])
            autonomie = float(ligne["autonomie_prevue"])
            risque = int(round(float(proba[i]) * 100))
            e = self.ecarts(ligne)
            notables = {k: texte for k, (z, texte) in e.items() if z >= ECART_NOTABLE}
            anomalie = score >= self.seuil_anomalie and bool(e) and max(z for z, _ in e.values()) >= ECART_ANOMALIE
            cause = max(e, key=lambda k: e[k][0]) if (anomalie and e) else None
            texte_anomalie = e[cause][1] if cause else None
            explication_autonomie = explications.expliquer_autonomie(autonomie, ligne, importances_autonomie, notables)
            explication_risque = explications.expliquer_risque(risque, ligne, importances_risque, texte_anomalie,
                                                               self.seuil_anomalie)
            resultats.append({
                "autonomieH": round(autonomie, 2),
                "autonomieExplication": explication_autonomie,
                "risque": risque,
                "risqueExplication": explication_risque,
                "anomalie": bool(anomalie),
                "scoreAnomalie": round(score, 3),
                "metriqueEnCause": cause,
                "anomalieExplication": (texte_anomalie[0].upper() + texte_anomalie[1:]) if texte_anomalie else None,
                "metriqueAlerte": METRIQUE_ALERTE.get(cause) if cause else None,
                "alertes24h": int(ligne["alertes_24h"]),
                "pannes24h": int(ligne["pannes_24h"]),
            })
        return resultats

    def resume(self) -> dict:
        """Métriques, date du dernier entraînement et importance des variables (page « IA » de l'ADMIN)."""
        def libelles(paires, metriques=False):
            return [{"variable": v, "libelle": (explications.LIBELLES_METRIQUES.get(v, v).capitalize() if metriques
                                                else LIBELLES_VARIABLES.get(v, v)), "importance": i}
                    for v, i in paires]
        return {
            "entraineLe": self.entraine_le.isoformat().replace("+00:00", "Z") if self.entraine_le else None,
            "source": self.source,
            "lignes": self.lignes,
            "metriques": self.metriques,
            "importances": {
                "anomalies": libelles(self.importances.get("anomalies", []), metriques=True),
                "autonomie": libelles(self.importances.get("autonomie", [])),
                "risque": libelles(self.importances.get("risque", [])),
            },
        }
