"""Évaluation reproductible hors ligne, sans base ni publication Kafka.

Depuis backend/ia-service : python scripts/verifier_evaluations.py
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from ia import caracteristiques, synthese  # noqa: E402
from ia.modeles import Modeles  # noqa: E402

if __name__ == "__main__":
    mesures, pannes, alertes = synthese.generer(nb_porteurs=16, jours=8, graine=2026)
    modeles = Modeles.entrainer(caracteristiques.calculer(mesures, pannes, alertes))
    print(json.dumps(modeles.metriques["evaluations"], ensure_ascii=False, indent=2))
