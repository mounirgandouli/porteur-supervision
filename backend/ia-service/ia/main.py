"""Point d'entrée : python -m ia.main (port 8088). Configuration par variables d'environnement (voir README du service)."""
import logging
import os
import threading
import time
from urllib.parse import quote_plus

import uvicorn

from .api import creer_app
from .assistant import Assistant
from .connaissances import BaseConnaissances
from .retours import BoucleRetours
from .historique import Historique
from .kafka import BoucleKafka
from .securite import Verificateur
from .service import LIGNES_REELLES_MIN, EntrainementEnCours, ServiceIA
from .stockage import Stockage

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s [%(name)s] %(message)s")
log = logging.getLogger("ia")


def url_locale() -> str:
    """URL de développement : le mot de passe vient de POSTGRES_PASSWORD (.env), jamais du code."""
    mot_de_passe = os.environ.get("POSTGRES_PASSWORD", "")
    if not mot_de_passe:
        raise SystemExit("Mot de passe PostgreSQL absent : définir POSTGRES_PASSWORD (.env) ou IA_BASE_URL.")
    return "postgresql+psycopg2://supervision:%s@localhost:5432/supervision" % quote_plus(mot_de_passe)


def adresse_base() -> str:
    """IA_BASE_URL si elle est fournie (Docker) ; sinon seulement alors, l'URL de développement (qui exige POSTGRES_PASSWORD)."""
    return os.environ.get("IA_BASE_URL") or url_locale()


def env(nom: str, defaut: str) -> str:
    return os.environ.get(nom, defaut)


def reentrainer_periodiquement(service: ServiceIA, periode_min: float):
    while True:
        time.sleep(periode_min * 60)
        try:
            service.entrainer("PERIODIQUE")
        except EntrainementEnCours:
            log.info("Réentraînement périodique ignoré : un entraînement est déjà en cours")
        except Exception as e:
            log.warning("Réentraînement périodique impossible : %s", e)


def main():
    stockage = None
    url = adresse_base()
    for essai in range(30):  # PostgreSQL peut démarrer après le service
        try:
            stockage = Stockage(url)
            break
        except Exception as e:
            log.warning("Base %s indisponible (%s), nouvel essai", url.split("@")[-1], e)
            time.sleep(2)
    historique = Historique(int(env("IA_TAILLE_HISTORIQUE", "3000")), float(env("IA_ACCELERATION_DEFAUT", "288")))
    kafka_actif = env("IA_KAFKA_ENABLED", "true") == "true"
    boucle = None
    service = ServiceIA(historique, stockage, graine=int(env("IA_GRAINE", "2026")),
                        jours_synthetiques=float(env("IA_JOURS_SYNTHETIQUES", "12")),
                        validite_s=float(env("IA_VALIDITE_PREDICTION_S", "60")),
                        lignes_reelles_min=int(env("IA_LIGNES_REELLES_MIN", str(LIGNES_REELLES_MIN))))
    if kafka_actif:
        boucle = BoucleKafka(service, env("SPRING_KAFKA_BOOTSTRAP_SERVERS", "localhost:9092"),
                             float(env("IA_HISTORIQUE_H", "3")),
                             {"parc": "parc", "mesures": "mesures", "pannes": "pannes", "alertes": "alertes",
                              "predictions": env("IA_TOPIC_PREDICTIONS", "predictions")})
        service._publier = boucle.publier

    # Assistant : base de connaissances en base (schéma ia) ; sans base, repli sur les fichiers du corpus.
    dossier_corpus = env("IA_CORPUS_DIR", "/app/corpus" if os.path.isdir("/app/corpus") else "../../docs")
    base = retours = None
    if stockage is not None:
        base = BaseConnaissances(stockage, Assistant.depuis_environnement(dossier_corpus, avec_corpus=False))
        importes = base.importer_si_vide(dossier_corpus)  # premier démarrage seulement
        base.recharger()
        if importes:
            log.info("Documents importés au premier démarrage : %s", ", ".join(importes))
        if kafka_actif:
            retours = BoucleRetours(base, env("SPRING_KAFKA_BOOTSTRAP_SERVERS", "localhost:9092"),
                                    env("IA_TOPIC_INTERVENTIONS", "interventions"))

    def demarrer():
        def en_fond():
            service.demarrer()
            if boucle:
                boucle.demarrer()
            if retours:
                retours.demarrer()
            threading.Thread(target=reentrainer_periodiquement,
                             args=(service, float(env("IA_PERIODE_ENTRAINEMENT_MIN", "30"))), daemon=True).start()
        threading.Thread(target=en_fond, name="demarrage-ia", daemon=True).start()

    verificateur = Verificateur(
        env("SECURITE_ISSUER", "http://localhost:8180/realms/tukhnanutha"),
        env("SECURITE_AUDIENCE", "supervision-api"),
        env("SECURITE_JWK_SET_URI", "http://localhost:8180/realms/tukhnanutha/protocol/openid-connect/certs"))
    app = creer_app(service, verificateur, au_demarrage=demarrer, base=base,
                    assistant=None if base else Assistant.depuis_environnement(dossier_corpus))
    uvicorn.run(app, host="0.0.0.0", port=int(env("SERVER_PORT", "8088")), log_level="info")


if __name__ == "__main__":
    main()
