"""Validité en secondes réelles depuis la mesure, indépendante de l'accélération simulée."""
from datetime import datetime, timezone
from .historique import instant


def actualiser(prediction, maintenant, validite_s):
    resultat = dict(prediction)
    mesure = instant(prediction.get("mesureLe") or prediction.get("horodatage"))
    age = maintenant.timestamp() - mesure if mesure is not None else None
    resultat.update(mesureLe=prediction.get("mesureLe") or prediction.get("horodatage"),
                    ancienneteSecondes=round(age, 3) if age is not None else None,
                    validiteSecondes=validite_s,
                    expireLe=datetime.fromtimestamp(mesure + validite_s, timezone.utc).isoformat()
                    if mesure is not None else None,
                    fraicheur="ACTUELLE" if age is not None and 0 <= age <= validite_s else "PERIMEE")
    return resultat
