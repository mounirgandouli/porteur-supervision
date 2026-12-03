"""Abonnements Kafka (confluent-kafka) et publication des prédictions.

Un seul consommateur pour les quatre topics, sans offsets validés : à chaque démarrage, « parc » est relu depuis le
début (registre complet) et « mesures », « pannes », « alertes » depuis quelques heures (historique glissant). Seules
les mesures récentes (moins d'une minute) donnent lieu à une prédiction publiée sur « predictions ».
"""
import json
import logging
import threading
import time

from .service import ServiceIA

log = logging.getLogger("ia.kafka")

RECENTE_S = 60


class BoucleKafka:

    def __init__(self, service: ServiceIA, bootstrap: str, historique_h: float, topics: dict):
        self._service = service
        self._bootstrap = bootstrap
        self._historique_h = historique_h
        self._topics = topics
        self._actif = False
        self._fil = None
        self._producteur = None

    def publier(self, cle: str, prediction: dict):
        if self._producteur is None:
            return
        self._producteur.produce(self._topics["predictions"], key=cle.encode(),
                                 value=json.dumps(prediction, ensure_ascii=False).encode())
        self._producteur.poll(0)

    def demarrer(self):
        from confluent_kafka import Producer
        self._producteur = Producer({"bootstrap.servers": self._bootstrap, "linger.ms": 50,
                                     "message.timeout.ms": 10000})
        self._creer_topics()
        self._actif = True
        self._fil = threading.Thread(target=self._boucle, name="kafka-ia", daemon=True)
        self._fil.start()

    def arreter(self):
        self._actif = False
        if self._producteur:
            self._producteur.flush(5)

    def _creer_topics(self):
        """« predictions » et « pannes » existent avant qu'on s'y abonne (création idempotente)."""
        from confluent_kafka.admin import AdminClient, NewTopic
        try:
            admin = AdminClient({"bootstrap.servers": self._bootstrap})
            for topic, f in admin.create_topics([NewTopic(t, 1, 1) for t in (self._topics["predictions"],
                                                                          self._topics["pannes"])]).items():
                try:
                    f.result(10)
                except Exception:
                    pass  # existe déjà
        except Exception as e:
            log.warning("Création des topics impossible : %s", e)

    def _au_rattachement(self, consommateur, partitions):
        from confluent_kafka import OFFSET_BEGINNING, TopicPartition
        depuis_ms = int((time.time() - self._historique_h * 3600) * 1000)
        par_temps = [TopicPartition(p.topic, p.partition, depuis_ms) for p in partitions
                     if p.topic != self._topics["parc"]]
        positions = consommateur.offsets_for_times(par_temps, timeout=10) if par_temps else []
        for p in partitions:
            if p.topic == self._topics["parc"]:
                p.offset = OFFSET_BEGINNING
        for p in positions:
            for q in partitions:
                if q.topic == p.topic and q.partition == p.partition:
                    q.offset = p.offset if p.offset >= 0 else -1  # -1 : fin du topic (rien de plus récent)
        consommateur.assign(partitions)
        log.info("Relecture : parc depuis le début, autres topics depuis %s h", self._historique_h)

    def _boucle(self):
        from confluent_kafka import Consumer
        while self._actif:
            try:
                consommateur = Consumer({"bootstrap.servers": self._bootstrap, "group.id": "ia-service",
                                         "enable.auto.commit": False, "auto.offset.reset": "latest"})
                consommateur.subscribe([self._topics[t] for t in ("parc", "mesures", "pannes", "alertes")],
                                       on_assign=self._au_rattachement)
                while self._actif:
                    messages = consommateur.consume(500, 1.0)
                    self._traiter(messages)
                consommateur.close()
            except Exception as e:  # le broker revient : on se réabonne
                log.warning("Kafka indisponible (%s), nouvel essai dans 5 s", e)
                time.sleep(5)

    def _traiter(self, messages):
        mesures, recentes = [], False
        limite_ms = (time.time() - RECENTE_S) * 1000
        for message in messages:
            if message.error():
                continue
            try:
                charge = json.loads(message.value())
            except Exception:
                continue
            topic = message.topic()
            try:
                if topic == self._topics["mesures"]:
                    mesures.append(charge)
                    recentes = recentes or message.timestamp()[1] >= limite_ms
                elif topic == self._topics["pannes"]:
                    self._service.traiter_panne(charge)
                elif topic == self._topics["alertes"]:
                    self._service.traiter_alerte(charge)
                elif topic == self._topics["parc"]:
                    self._service.traiter_parc(charge)
            except Exception as e:  # un message illisible ne bloque pas la suite
                log.warning("Message du topic %s ignoré : %s", topic, e)
        if mesures:
            try:
                self._service.traiter_mesures(mesures, predire=recentes)
            except Exception as e:
                log.warning("Lot de mesures ignoré : %s", e)
