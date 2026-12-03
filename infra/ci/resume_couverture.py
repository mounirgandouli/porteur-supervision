#!/usr/bin/env python3
"""Résume la couverture JaCoCo par module (rapports target/site/jacoco/jacoco.xml).

Usage : python3 infra/ci/resume_couverture.py <dossier> [--markdown | --json]
  <dossier> : `backend` (un rapport par module) ou `simulator`.
Ne fait jamais échouer le pipeline : un module sans rapport est simplement signalé.
"""
import glob
import json
import os
import sys
import xml.etree.ElementTree as ET


def lire(chemin):
    """Retourne {type: (couverts, total)} pour les compteurs du rapport (niveau paquet racine)."""
    racine = ET.parse(chemin).getroot()
    compteurs = {}
    for c in racine.findall("counter"):
        manques, couverts = int(c.get("missed")), int(c.get("covered"))
        compteurs[c.get("type")] = (couverts, couverts + manques)
    return compteurs


def pourcentage(couple):
    if not couple or couple[1] == 0:
        return None
    return round(100.0 * couple[0] / couple[1], 1)


def rassembler(dossier):
    if os.path.isfile(os.path.join(dossier, "pom.xml")) and os.path.isdir(os.path.join(dossier, "src")) \
            and not glob.glob(os.path.join(dossier, "*", "pom.xml")):
        rapports = {os.path.basename(os.path.abspath(dossier)): os.path.join(dossier, "target", "site", "jacoco", "jacoco.xml")}
    else:
        rapports = {os.path.basename(os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(p))))): p
                    for p in glob.glob(os.path.join(dossier, "*", "target", "site", "jacoco", "jacoco.xml"))}
    lignes = []
    for module in sorted(rapports):
        chemin = rapports[module]
        if not os.path.isfile(chemin):
            lignes.append({"module": module, "lignes": None, "instructions": None, "branches": None, "classes": None})
            continue
        c = lire(chemin)
        lignes.append({"module": module, "lignes": pourcentage(c.get("LINE")), "instructions": pourcentage(c.get("INSTRUCTION")),
                       "branches": pourcentage(c.get("BRANCH")), "classes": c.get("CLASS", (0, 0))[1],
                       "lignes_couvertes": c.get("LINE", (0, 0))[0], "lignes_total": c.get("LINE", (0, 0))[1]})
    return lignes


def fmt(v):
    return "n/d" if v is None else f"{v:.1f} %"


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 0
    lignes = rassembler(argv[1])
    if "--json" in argv:
        print(json.dumps(lignes, ensure_ascii=False, indent=2))
    else:
        titre = "### Couverture JaCoCo\n\n" if "--markdown" in argv else ""
        print(titre + "| Module | Lignes | Instructions | Branches |\n| --- | ---: | ---: | ---: |")
        for l in lignes:
            print(f"| {l['module']} | {fmt(l['lignes'])} | {fmt(l['instructions'])} | {fmt(l['branches'])} |")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
