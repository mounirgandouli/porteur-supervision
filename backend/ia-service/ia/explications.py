"""Explications en français des prédictions, à partir des variables les plus importantes."""
from .domaine import AUTONOMIE_MAX_H, LIBELLES_METRIQUES, SEUIL_BATTERIE_FAIBLE_PCT

UNITES = {"CONSOMMATION": "W", "PRODUCTION": "W", "DEBIT": "Mbps", "TEMPERATURE": "°C"}


def nombre(valeur: float, decimales: int = 1) -> str:
    """Format français : 2,3 ; 12 ; 1 250."""
    if valeur is None:
        return "?"
    if abs(valeur - round(valeur)) < 1e-9 or abs(valeur) >= 100:
        texte = f"{round(valeur):,}".replace(",", " ")
    else:
        texte = f"{valeur:.{decimales}f}".replace(".", ",")
    return texte


def pluriel(n: int, singulier: str, pluriel_: str) -> str:
    return f"{n} {singulier if n <= 1 else pluriel_}"


def ecart(metrique: str, valeur: float, normale: float, periode: str) -> str:
    """« consommation 2,3 fois supérieure à la normale de nuit (412 W au lieu de 180 W) »."""
    nom = LIBELLES_METRIQUES.get(metrique, metrique.lower())
    if metrique == "ECRAN":
        return "écran éteint alors qu'il devrait être allumé"
    unite = UNITES.get(metrique, "")
    if metrique == "TEMPERATURE":
        diff = valeur - normale
        sens = "au-dessus" if diff >= 0 else "en dessous"
        return (f"température de {nombre(valeur)} °C, {nombre(abs(diff))} °C {sens} de la normale de {periode} "
                f"({nombre(normale)} °C)")
    e = "" if metrique == "DEBIT" else "e"  # accord : le débit, la consommation, la production
    if normale <= 1e-6 or (valeur > 0 and normale / max(valeur, 1e-9) > 50):
        if valeur <= 1e-6:
            return f"{nom} nul{'' if e == '' else 'le'}"
        return f"{nom} de {nombre(valeur)} {unite} alors qu'{'il' if e == '' else 'elle'} est normalement quasi "                f"nul{'' if e == '' else 'le'} de {periode}"
    if valeur <= 1e-6:
        return f"{nom} nul{'' if e == '' else 'le'} alors que la normale de {periode} est de {nombre(normale)} {unite}"
    rapport = valeur / normale
    if rapport >= 1:
        return (f"{nom} {nombre(rapport)} fois supérieur{e} à la normale de {periode} "
                f"({nombre(valeur)} {unite} au lieu de {nombre(normale)} {unite})")
    return (f"{nom} {nombre(1 / rapport)} fois inférieur{e} à la normale de {periode} "
            f"({nombre(valeur)} {unite} au lieu de {nombre(normale)} {unite})")


def texte_autonomie(autonomie_h: float) -> str:
    if autonomie_h >= AUTONOMIE_MAX_H - 0.5:
        return f"plus de {int(AUTONOMIE_MAX_H)} h"
    if autonomie_h < 1:
        return f"{round(autonomie_h * 60)} min"
    return f"{nombre(autonomie_h)} h"


def facteur_autonomie(variable: str, ligne: dict, ecarts: dict) -> str | None:
    """Une variable importante du modèle d'autonomie, décrite avec sa valeur pour ce Porteur."""
    if variable == "batterie":
        return f"charge de {nombre(ligne['batterie'])} %"
    if variable == "tendance":
        t = ligne["tendance"]
        if abs(t) < 0.5:
            return "charge stable sur les 30 dernières minutes"
        return f"charge en {'baisse' if t < 0 else 'hausse'} de {nombre(abs(t))} points par heure"
    if variable == "consommation":
        return ecarts.get("CONSOMMATION") or f"consommation de {nombre(ligne['consommation'])} W"
    if variable == "production":
        return ecarts.get("PRODUCTION") or f"production de {nombre(ligne['production'])} W"
    if variable == "autonomie_tendance":  # charge ÷ tendance : on cite la tendance
        return facteur_autonomie("tendance", ligne, ecarts)
    if variable in ("heure_sin", "heure_cos"):
        return "nuit en cours, sans production solaire" if ligne["periode"] == "nuit" else "journée en cours"
    if variable.startswith("type_") and ligne.get(variable):
        return f"type {variable[-1]}"
    return None


def expliquer_autonomie(autonomie_h: float, ligne: dict, importances: list, ecarts: dict) -> str:
    if ligne["batterie"] < SEUIL_BATTERIE_FAIBLE_PCT:
        return f"Batterie déjà sous {nombre(SEUIL_BATTERIE_FAIBLE_PCT)} % ({nombre(ligne['batterie'])} %)."
    facteurs = []
    for variable, _ in importances:
        texte = facteur_autonomie(variable, ligne, ecarts)
        if texte and texte not in facteurs:
            facteurs.append(texte)
        if len(facteurs) == 3:
            break
    return (f"Autonomie prévue : {texte_autonomie(autonomie_h)} avant de passer sous "
            f"{nombre(SEUIL_BATTERIE_FAIBLE_PCT)} % — {', '.join(facteurs)}.")


def expliquer_risque(risque: int, ligne: dict, importances: list, anomalie: str | None, seuil_anomalie: float) -> str:
    """Seuls les facteurs qui aggravent le risque sont cités, dans l'ordre d'importance du modèle."""
    facteurs = []
    for variable, _ in importances:
        if variable == "score_anomalie" and anomalie and ligne["score_anomalie"] >= seuil_anomalie:
            facteurs.append(f"anomalie : {anomalie}")
        elif variable == "autonomie_prevue" and ligne["batterie"] < SEUIL_BATTERIE_FAIBLE_PCT:
            facteurs.append(f"batterie déjà sous {nombre(SEUIL_BATTERIE_FAIBLE_PCT)} %")
        elif variable == "autonomie_prevue" and ligne["autonomie_prevue"] < 6:
            facteurs.append(f"autonomie prévue de {texte_autonomie(ligne['autonomie_prevue'])}")
        elif variable == "pannes_24h" and ligne["pannes_24h"] > 0:
            facteurs.append(pluriel(int(ligne["pannes_24h"]), "panne", "pannes") + " sur les dernières 24 h")
        elif variable == "alertes_24h" and ligne["alertes_24h"] > 0:
            facteurs.append(pluriel(int(ligne["alertes_24h"]), "alerte", "alertes") + " sur les dernières 24 h")
    if not facteurs:
        return f"Risque de panne dans l'heure : {risque}/100 — aucun signe de panne, fonctionnement normal."
    return f"Risque de panne dans l'heure : {risque}/100 — {', '.join(facteurs)}."
