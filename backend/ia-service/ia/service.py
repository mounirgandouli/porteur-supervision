"""Orchestration : historique → prédictions expliquées → topic « predictions » ; entraînements périodiques ou à la demande."""
import logging
import threading
from collections import Counter, deque
from datetime import datetime, timezone

import pandas as pd

from . import caracteristiques, synthese
from . import domaine
from .domaine import METRIQUE_ALERTE, METRIQUE_ALERTE_PANNE
from .historique import Historique
from .modeles import Modeles
from .fraicheur import actualiser
from .recommandations import recommander

log = logging.getLogger("ia.service")

# Seuils de l'alerte préventive (domaine.py) : la prédiction met en avant ce qui la déclenchera.
ANOMALIES_GARDEES = 20
# Plancher de lignes issues du simulateur en fonctionnement : en dessous, elles ne sont pas mêlées à l'amorçage
# (quelques minutes de mesures donneraient des métriques fragiles) et l'évaluation réelle est « indisponible ».
LIGNES_REELLES_MIN = 300


class EntrainementEnCours(Exception):
    """Un entraînement est déjà en cours (409 côté API)."""


class ServiceIA:

    def __init__(self, historique: Historique | None = None, stockage=None, publier=None, graine: int = 2026,
                 jours_synthetiques: float = 12, porteurs_synthetiques: int = 24,
                 horloge=None, validite_s: float = 60, lignes_reelles_min: int = LIGNES_REELLES_MIN):
        """publier(cle, prediction) : publication sur le topic « predictions » (None : rien n'est publié)."""
        self.historique = historique or Historique()
        self.stockage = stockage
        self._publier = publier
        self.horloge = horloge or (lambda: datetime.now(timezone.utc))
        if validite_s <= 0:
            raise ValueError("La validité des prédictions doit être positive")
        self.validite_s = validite_s
        self.lignes_reelles_min = lignes_reelles_min
        self._graine = graine
        self._jours = jours_synthetiques
        self._porteurs = porteurs_synthetiques
        self._verrou = threading.RLock()
        self._verrou_entrainement = threading.Lock()
        self._jeu_amorcage = None
        self.modeles: Modeles | None = None
        self.predictions: dict[str, dict] = {}
        self.anomalies: dict[str, deque] = {}

    # ------------------------------------------------------------------ démarrage et entraînement

    def demarrer(self):
        """Recharge les derniers modèles stockés, sinon entraîne sur le jeu d'amorçage."""
        if self.stockage:
            self.modeles = self.stockage.derniers_modeles()
        if self.modeles is None:
            self.entrainer("DEMARRAGE")
        else:
            log.info("Modèles du %s rechargés (%s)", self.modeles.entraine_le, self.modeles.source)

    def _amorcage(self) -> pd.DataFrame:
        if self._jeu_amorcage is None:
            m, p, a = synthese.generer(nb_porteurs=self._porteurs, jours=self._jours, graine=self._graine)
            self._jeu_amorcage = caracteristiques.calculer(m, p, a)
            self._jeu_amorcage["origine"] = "SYNTHETIQUE"
            self._jeu_amorcage["code"] = "synthese:" + self._jeu_amorcage["code"]
        return self._jeu_amorcage

    def entrainer(self, declencheur: str = "MANUEL") -> dict:
        """Entraîne sur la simulation en fonctionnement et l'amorçage, évalués séparément.

        Un seul entraînement à la fois : un second appel lève EntrainementEnCours au lieu d'attendre."""
        if not self._verrou_entrainement.acquire(blocking=False):
            raise EntrainementEnCours("Un entraînement est déjà en cours.")
        try:
            return self._entrainer(declencheur)
        finally:
            self._verrou_entrainement.release()

    def _entrainer(self, declencheur: str) -> dict:
        jeu = self._amorcage()
        source = f"synthétique ({len(jeu)} lignes)"
        mesures, pannes, alertes = self.historique.jeux()
        reel = None
        raison_reel = "Aucune mesure de simulation en fonctionnement disponible."
        if len(mesures):
            candidat = caracteristiques.calculer(mesures, pannes, alertes)
            if len(candidat) >= self.lignes_reelles_min:
                reel = candidat
                reel["origine"] = "SIMULATION_EN_FONCTIONNEMENT"
                jeu = pd.concat([jeu, reel], ignore_index=True)
                source = f"simulation en fonctionnement ({len(reel)} lignes) + {source}"
            else:
                raison_reel = (f"Moins de {self.lignes_reelles_min} lignes de simulation en fonctionnement "
                               f"({len(candidat)}) : entraînement sur l'amorçage seul.")
        modeles = Modeles.entrainer(jeu, graine=self._graine, source=source)
        if reel is None:
            # L'absence de données opérationnelles reste visible, sans emprunter les scores synthétiques.
            for protocole in ("chronologique", "porteurs_exclus"):
                modeles.metriques["evaluations"].append({"origine": "SIMULATION_EN_FONCTIONNEMENT",
                    "protocole": protocole, "statut": "évaluation indisponible",
                    "raison": raison_reel, "metriques": None})
        if self.stockage:
            try:
                self.stockage.enregistrer(modeles, declencheur)
            except Exception as e:  # la base indisponible ne doit pas empêcher de prédire
                log.warning("Entraînement non enregistré : %s", e)
        self.modeles = modeles
        log.info("Entraînement %s terminé : %s ; %s", declencheur, source, modeles.metriques)
        return self.etat_modeles()

    # ------------------------------------------------------------------ messages Kafka

    def traiter_mesures(self, messages: list, predire: bool = True) -> list:
        """Lot de mesures ; seules les mesures récentes sont prédites (relecture du topic au démarrage : historique seul)."""
        codes = []
        for m in messages:
            mesure = self.historique.ajouter_mesure(m)
            if mesure and predire and mesure["code"] not in codes:
                codes.append(mesure["code"])
        return [p for p in (self.predire(code) for code in codes) if p]

    def traiter_panne(self, e: dict):
        self.historique.ajouter_panne(e)

    def traiter_alerte(self, message: dict):
        """Enveloppe {type, alerte} du service Alertes, ou alerte seule (anciens messages)."""
        self.historique.ajouter_alerte(message.get("alerte") or message)

    def traiter_parc(self, e: dict):
        self.historique.appliquer_parc(e)
        code = e.get("porteurCode")
        if code and not self.historique.prediction_autorisee(code):
            with self._verrou:
                self.predictions.pop(code, None)

    # ------------------------------------------------------------------ prédictions

    def predire(self, code: str) -> dict | None:
        modeles = self.modeles
        if modeles is None or not self.historique.prediction_autorisee(code):
            return None
        mesures, pannes, alertes = self.historique.jeux([code], fenetre_h=self.historique.fenetre_prediction())
        if mesures.empty:
            return None
        variables = caracteristiques.calculer(mesures, pannes, alertes, etiquettes=False).tail(1)
        resultat = modeles.predire(variables)[0]
        derniere = self.historique.derniere_mesure(code)
        recentes = self.historique.pannes_recentes(code, derniere["t"])
        prediction = {
            "porteurCode": code,
            "type": derniere["type"],
            "ville": derniere.get("ville"),
            "horodatage": derniere.get("horodatage"),
            "heureSimulee": derniere.get("heureSimulee"),
            "mesureLe": derniere.get("horodatage"),
            "calculeeLe": self.horloge().isoformat(),
            "batteriePct": derniere["batterie"],
            **resultat,
            "pannesRecentes": sorted({p for _, p in recentes}),
            "modeleEntraineLe": modeles.entraine_le.isoformat().replace("+00:00", "Z") if modeles.entraine_le else None,
        }
        prediction["metriqueAlerte"] = self._metrique_alerte(prediction, recentes)
        prediction["explication"] = self._explication(prediction)
        prediction = actualiser(prediction, self.horloge(), self.validite_s)
        prediction["maintenance"] = recommander(prediction)
        with self._verrou:
            self.predictions[code] = prediction
            self._noter_anomalie(prediction)
        if self._publier and prediction["fraicheur"] == "ACTUELLE":
            try:
                self._publier(code, prediction)
            except Exception as e:
                log.warning("Prédiction de %s non publiée : %s", code, e)
        return prediction

    @staticmethod
    def _metrique_alerte(p: dict, recentes: list) -> str:
        """Métrique en cause pour le routage de l'alerte préventive par filiale (service Alertes)."""
        if p["autonomieH"] < domaine.SEUIL_AUTONOMIE_H:
            return "BATTERIE_PCT"
        if p.get("metriqueEnCause"):
            return METRIQUE_ALERTE[p["metriqueEnCause"]]
        if recentes:
            panne = Counter(x for _, x in recentes).most_common(1)[0][0]
            return METRIQUE_ALERTE_PANNE.get(panne, "BATTERIE_PCT")
        return "BATTERIE_PCT"

    @staticmethod
    def _explication(p: dict) -> str:
        """Phrase principale : ce qui justifie une alerte préventive en premier."""
        if p["autonomieH"] < domaine.SEUIL_AUTONOMIE_H:
            return p["autonomieExplication"]
        if p["risque"] > domaine.SEUIL_RISQUE or not p["anomalie"]:
            return p["risqueExplication"]
        return "Anomalie : " + p["anomalieExplication"][0].lower() + p["anomalieExplication"][1:] + "."

    def _noter_anomalie(self, p: dict):
        """Anomalies récentes : les mesures anormales consécutives sur la même métrique forment une seule anomalie."""
        if not p["anomalie"]:
            for a in self.anomalies.get(p["porteurCode"], []):
                a["enCours"] = False
            return
        liste = self.anomalies.setdefault(p["porteurCode"], deque(maxlen=ANOMALIES_GARDEES))
        dernier = liste[-1] if liste else None
        if dernier and dernier["metrique"] == p["metriqueEnCause"] and dernier["enCours"]:
            dernier.update(fin=p["horodatage"], explication=p["anomalieExplication"],
                           score=max(dernier["score"], p["scoreAnomalie"]), mesures=dernier["mesures"] + 1)
        else:
            for a in liste:
                a["enCours"] = False
            liste.append({"debut": p["horodatage"], "fin": p["horodatage"], "metrique": p["metriqueEnCause"],
                          "metriqueAlerte": p["metriqueAlerte"], "explication": p["anomalieExplication"],
                          "score": p["scoreAnomalie"], "mesures": 1, "enCours": True})

    # ------------------------------------------------------------------ lectures (API)

    def etat_modeles(self) -> dict:
        resume = self.modeles.resume() if self.modeles else {}
        resume["historique"] = self.stockage.historique() if self.stockage else []
        resume["mesuresEnMemoire"] = self.historique.nombre_mesures()
        resume["acceleration"] = round(self.historique.acceleration(), 1)
        return resume

    def risques(self, limite: int = 20) -> list:
        with self._verrou:
            liste = [actualiser(p, self.horloge(), self.validite_s) for code, p in self.predictions.items()
                     if self.historique.prediction_autorisee(code)]
            for p in liste:
                p["maintenance"] = recommander(p)
        liste.sort(key=lambda p: (p["fraicheur"] != "ACTUELLE", -p["risque"], p["autonomieH"]))
        return liste[:max(1, limite)]

    def porteur(self, code: str) -> dict | None:
        with self._verrou:
            p = self.predictions.get(code)
            if p is None:
                return None
            resultat = actualiser(p, self.horloge(), self.validite_s)
            resultat["maintenance"] = recommander(resultat)
            resultat["anomaliesRecentes"] = [{**a, "enCours": a["enCours"] and resultat["fraicheur"] == "ACTUELLE"}
                for a in reversed(self.anomalies.get(code, []))]
            return resultat
