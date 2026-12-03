"""Retour d'expérience : consommation du topic Kafka « interventions » (publié par intervention-service).

Groupe dédié « ia-service-retours » (offsets validés, relecture depuis le début si le groupe est nouveau). On ne lit
qu'un sous-ensemble de InterventionDto : id, porteurCode, statut, rapport, dateFin. Le rejeu est sans doublon, car la
base de connaissances remplace le passage « Intervention #N » au lieu d'en ajouter un.
"""
import json
import logging
import threading
import time

from .connaissances import BaseConnaissances

log = logging.getLogger("ia.retours")


class BoucleRetours:

    def __init__(self, base: BaseConnaissances, bootstrap: str, topic: str = "interventions",
                 groupe: str = "ia-service-retours"):
        self._base = base
        self._bootstrap = bootstrap
        self._topic = topic
        self._groupe = groupe
        self._actif = False

    def demarrer(self):
        self._actif = True
        threading.Thread(target=self._boucle, name="kafka-retours", daemon=True).start()

    def arreter(self):
        self._actif = False

    def _boucle(self):
        from confluent_kafka import Consumer
        while self._actif:
            try:
                consommateur = Consumer({"bootstrap.servers": self._bootstrap, "group.id": self._groupe,
                                         "enable.auto.commit": True, "auto.offset.reset": "earliest"})
                consommateur.subscribe([self._topic])
                while self._actif:
                    self.traiter(consommateur.consume(100, 1.0))
                consommateur.close()
            except Exception as e:  # le broker revient : on se réabonne
                log.warning("Kafka indisponible pour les retours d'expérience (%s), nouvel essai dans 5 s", type(e).__name__)
                time.sleep(5)

    def traiter(self, messages) -> int:
        """Une erreur de base ou un message illisible ne doit jamais arrêter la boucle."""
        charges = []
        for message in messages:
            if message.error():
                continue
            try:
                charge = json.loads(message.value())
            except Exception:
                continue
            if isinstance(charge, dict):
                charges.append(charge)
        if not charges:
            return 0
        try:
            return self._base.enregistrer_interventions(charges)
        except Exception as e:
            log.warning("Retours d'expérience non enregistrés (%s)", type(e).__name__)
            return 0
