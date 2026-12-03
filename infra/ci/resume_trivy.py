#!/usr/bin/env python3
"""Résume un rapport Trivy JSON (vulnérabilités par sévérité, dont celles qui ont un correctif) en Markdown."""
import json
import sys
from collections import Counter


def main(chemin):
    with open(chemin, encoding="utf-8") as f:
        rapport = json.load(f)
    total, corrigeables = Counter(), Counter()
    details = []
    for resultat in rapport.get("Results") or []:
        for v in resultat.get("Vulnerabilities") or []:
            total[v.get("Severity", "?")] += 1
            if v.get("FixedVersion"):
                corrigeables[v.get("Severity", "?")] += 1
                if v.get("Severity") == "CRITICAL":
                    details.append(f"| {v.get('VulnerabilityID')} | {v.get('PkgName')} | {v.get('InstalledVersion')} | {v.get('FixedVersion')} |")
    print(f"### Trivy : {rapport.get('ArtifactName', chemin)}\n")
    print("| Sévérité | Trouvées | Avec correctif |\n| --- | ---: | ---: |")
    for s in ("CRITICAL", "HIGH", "MEDIUM", "LOW"):
        print(f"| {s} | {total.get(s, 0)} | {corrigeables.get(s, 0)} |")
    if details:
        print("\n| CVE critique corrigeable | Paquet | Installé | Corrigé en |\n| --- | --- | --- | --- |")
        print("\n".join(details))


if __name__ == "__main__":
    main(sys.argv[1])
