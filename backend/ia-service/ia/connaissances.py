"""Base de connaissances de l'assistant : documents et passages stockés (schéma « ia »), index TF-IDF rechargé à chaud.

Deux origines :
- DOCUMENTATION : la documentation d'usage de docs/ (importée au premier démarrage si la base est vide) et les
  documents métier ajoutés par l'ADMIN ;
- RETOUR_EXPERIENCE : le rapport d'une intervention TERMINEE, lu sur le topic Kafka « interventions » (sous-ensemble de
  InterventionDto : id, porteurCode, statut, rapport, dateFin). La source « Intervention #N » est unique : un rejeu
  remplace le passage au lieu de le dupliquer.

Après chaque ajout, suppression ou retour d'expérience, l'index est reconstruit sans redémarrage.
"""
import logging
import re
import threading
from datetime import datetime, timezone
from pathlib import Path

from .assistant import Assistant, Passage, contient_secret, decouper, exclu
from .stockage import DocumentExistant, Stockage

log = logging.getLogger("ia.connaissances")

TAILLE_DOCUMENT_MAX = 200_000        # caractères
NOM_VALIDE = re.compile(r"^[\w][\w .()\-]{0,115}\.(md|txt)$", re.IGNORECASE)
RAPPORT_MAX = 1000
DOCUMENTATION = "DOCUMENTATION"
RETOUR_EXPERIENCE = "RETOUR_EXPERIENCE"


class DocumentInvalide(ValueError):
    """Document refusé (nom, taille, contenu vide ou ressemblant à un secret) : 422."""


class BaseConnaissances:

    def __init__(self, stockage: Stockage, assistant: Assistant):
        self._stockage = stockage
        self.assistant = assistant
        self._verrou = threading.Lock()  # une seule écriture + reconstruction d'index à la fois

    # ----- index -----
    def recharger(self) -> int:
        passages = [Passage(l["source"], l["section"], l["texte"], l["origine"], l["porteur"], l["date"])
                    for l in self._stockage.tous_les_passages()]
        self.assistant.recharger(passages)
        return len(passages)

    # ----- import initial -----
    def importer_si_vide(self, dossier: str | Path) -> list[str]:
        """Au premier démarrage (base vide) : la documentation d'usage de docs/, mêmes exclusions que le corpus."""
        with self._verrou:
            if self._stockage.nombre_documents() > 0:
                return []
            importes = []
            for chemin in sorted(Path(dossier).glob("*.md")) if Path(dossier).is_dir() else []:
                if exclu(chemin.name):
                    continue
                try:
                    texte = chemin.read_text(encoding="utf-8")
                except (OSError, UnicodeDecodeError):
                    continue
                if contient_secret(texte):
                    log.warning("Fichier non importé (valeur ressemblant à un secret) : %s", chemin.name)
                    continue
                passages = [(p.section, p.texte) for p in decouper(chemin.name, texte)]
                if passages:
                    self._stockage.ajouter_document(chemin.name, chemin.name, DOCUMENTATION, passages)
                    importes.append(chemin.name)
        self.recharger()
        log.info("Base de connaissances : %d documents importés depuis %s", len(importes), dossier)
        return importes

    # ----- documents métier (ADMIN) -----
    def ajouter(self, nom: str, contenu: str, titre: str | None = None) -> dict:
        nom = (nom or "").strip()
        if not NOM_VALIDE.match(nom):
            raise DocumentInvalide("Nom de fichier attendu : lettres, chiffres, espaces, . _ - ( ), extension .md ou .txt")
        if len(contenu) > TAILLE_DOCUMENT_MAX:
            raise DocumentInvalide(f"Document trop volumineux (maximum {TAILLE_DOCUMENT_MAX // 1000} 000 caractères)")
        if contient_secret(contenu):
            raise DocumentInvalide("Le document contient une valeur qui ressemble à un secret : il n'est pas enregistré")
        passages = [(p.section, p.texte) for p in decouper(nom, contenu)]
        if not passages:
            raise DocumentInvalide("Aucun passage exploitable dans ce document (texte trop court ou vide)")
        with self._verrou:
            identifiant = self._stockage.ajouter_document(nom, (titre or nom).strip() or nom, DOCUMENTATION, passages)
            self.recharger()
        return self._stockage.document(identifiant)

    def lister(self) -> list[dict]:
        return self._stockage.lister_documents()

    def supprimer(self, identifiant: int) -> bool:
        with self._verrou:
            supprime = self._stockage.supprimer_document(identifiant)
            if supprime:
                self.recharger()
        return supprime

    # ----- retours d'expérience (interventions terminées) -----
    def enregistrer_interventions(self, charges: list[dict]) -> int:
        """Retient les interventions TERMINEE avec un rapport ; l'index est rechargé une fois pour tout le lot."""
        retenues = 0
        with self._verrou:
            for charge in charges:
                passage = passage_retour(charge)
                if passage is None:
                    continue
                source, code, date, texte = passage
                self._stockage.ajouter_document(source, source, RETOUR_EXPERIENCE, [(f"Porteur {code}", texte)],
                                                porteur_code=code, date=date, remplacer=True)
                retenues += 1
            if retenues:
                self.recharger()
        return retenues


def passage_retour(charge: dict):
    """(source, code du Porteur, date, texte) d'une intervention TERMINEE avec rapport, sinon None."""
    try:
        if charge.get("statut") != "TERMINEE":
            return None
        rapport = " ".join(str(charge.get("rapport") or "").split())[:RAPPORT_MAX]
        identifiant, code = int(charge["id"]), str(charge["porteurCode"])
    except (KeyError, TypeError, ValueError, AttributeError):
        return None
    if not rapport or contient_secret(rapport):
        return None
    try:
        date = datetime.fromisoformat(str(charge["dateFin"]).replace("Z", "+00:00"))
        if date.tzinfo is None:
            date = date.replace(tzinfo=timezone.utc)
    except (KeyError, ValueError):
        date = datetime.now(timezone.utc)
    if rapport[-1] not in ".!?":
        rapport += "."
    texte = f"Intervention #{identifiant} – Porteur {code} – {date.strftime('%d/%m/%Y')} : {rapport}"
    return f"Intervention #{identifiant}", code, date, texte


__all__ = ["BaseConnaissances", "DocumentExistant", "DocumentInvalide", "passage_retour"]
