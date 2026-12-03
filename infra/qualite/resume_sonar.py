#!/usr/bin/env python3
"""Affiche, pour chaque projet SonarQube, bugs, vulnérabilités, code smells, duplication et couverture.
Usage : resume_sonar.py <url> <jeton>"""
import base64
import json
import sys
import urllib.parse
import urllib.request

PROJETS = ["porteur-supervision-backend", "porteur-supervision-simulateur", "porteur-supervision-frontend", "porteur-supervision-ia-service"]
METRIQUES = ["ncloc", "bugs", "vulnerabilities", "code_smells", "duplicated_lines_density", "coverage", "security_hotspots"]


def appel(url, jeton, chemin, **params):
    requete = urllib.request.Request(f"{url}{chemin}?{urllib.parse.urlencode(params)}")
    requete.add_header("Authorization", "Basic " + base64.b64encode(f"{jeton}:".encode()).decode())
    with urllib.request.urlopen(requete, timeout=30) as r:
        return json.load(r)


def main(url, jeton):
    print("| Projet | Lignes | Bugs | Vulnérabilités | Code smells | Duplication | Couverture | Points sensibles |")
    print("| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |")
    for cle in PROJETS:
        try:
            mesures = {m["metric"]: m.get("value") for m in
                       appel(url, jeton, "/api/measures/component", component=cle, metricKeys=",".join(METRIQUES))["component"]["measures"]}
        except Exception as e:  # projet absent ou non analysé
            print(f"| {cle} | non analysé ({e}) | | | | | | |")
            continue

        def g(k, suffixe=""):
            return mesures[k] + suffixe if mesures.get(k) is not None else "n/d"

        print(f"| {cle} | {g('ncloc')} | {g('bugs')} | {g('vulnerabilities')} | {g('code_smells')} | "
              f"{g('duplicated_lines_density', ' %')} | {g('coverage', ' %')} | {g('security_hotspots')} |")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
