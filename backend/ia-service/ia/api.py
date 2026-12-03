"""API REST du service IA (/api/ia, derrière la gateway).

Droits : ADMIN = page « IA » (métriques, réentraînement) ; ADMIN, OPERATEUR, DIRECTION = Porteurs à risque ;
+ TECHNICIEN = prédiction d'un Porteur (ses interventions) et assistant documentaire. RESPONSABLE_FILIALE : rien ici, son espace (service
Rapports) reprend les prédictions de son métier.
"""
import math

from fastapi import Depends, FastAPI, HTTPException, Query
from fastapi.concurrency import run_in_threadpool
from fastapi.responses import Response
from pydantic import BaseModel, Field
from prometheus_client import CONTENT_TYPE_LATEST, generate_latest

from .assistant import LONGUEUR_QUESTION_MAX, Assistant
from .connaissances import TAILLE_DOCUMENT_MAX, BaseConnaissances, DocumentInvalide
from .stockage import DocumentExistant
from .securite import exiger
from .service import EntrainementEnCours, ServiceIA

LECTURE_RISQUES = ("ADMIN", "OPERATEUR", "DIRECTION")
LECTURE_DOCUMENTS = ("ADMIN", "OPERATEUR")
LECTURE_PORTEUR = ("ADMIN", "OPERATEUR", "DIRECTION", "TECHNICIEN")


def assainir(valeur):
    """Remplace récursivement NaN et infini par None (JSON strict, la page « IA » affiche « — »)."""
    if isinstance(valeur, float):
        return valeur if math.isfinite(valeur) else None
    if isinstance(valeur, dict):
        return {k: assainir(v) for k, v in valeur.items()}
    if isinstance(valeur, (list, tuple)):
        return [assainir(v) for v in valeur]
    return valeur


class QuestionAssistant(BaseModel):
    question: str = Field(min_length=3, max_length=LONGUEUR_QUESTION_MAX)
    codePorteur: str | None = Field(default=None, pattern=r"^[A-Za-z0-9_-]{1,40}$")


class DocumentEntrant(BaseModel):
    nom: str = Field(min_length=3, max_length=120)
    contenu: str = Field(min_length=1, max_length=TAILLE_DOCUMENT_MAX)
    titre: str | None = Field(default=None, max_length=300)


def creer_app(service: ServiceIA, verificateur, au_demarrage=None, assistant: Assistant | None = None,
              base: BaseConnaissances | None = None) -> FastAPI:
    assistant = base.assistant if base is not None else assistant
    app = FastAPI(title="ia-service", docs_url=None, redoc_url=None, openapi_url=None)
    app.state.service = service
    app.state.verificateur = verificateur
    if au_demarrage:
        app.add_event_handler("startup", au_demarrage)

    @app.get("/sante")
    def sante():
        return {"statut": "UP" if service.modeles else "DEMARRAGE"}

    @app.get("/metrics", include_in_schema=False)
    def metriques():
        """Métriques Prometheus (supervision technique). Jamais routé par la gateway : joignable seulement sur le réseau interne."""
        return Response(generate_latest(), media_type=CONTENT_TYPE_LATEST)

    @app.get("/api/ia/openapi.json", dependencies=[Depends(exiger("ADMIN"))], include_in_schema=False)
    def description_openapi():
        """Description OpenAPI (BNF5), réservée à ADMIN ; servie par la gateway sous GET /api/docs/ia."""
        return app.openapi()

    @app.get("/api/ia/modeles", dependencies=[Depends(exiger("ADMIN"))])
    def modeles():
        # Les entraînements anciens stockés peuvent contenir NaN/infini : JSON strict, ils deviennent null.
        return assainir(service.etat_modeles())

    @app.post("/api/ia/modeles/entrainement", dependencies=[Depends(exiger("ADMIN"))])
    async def entrainer():
        try:
            return await run_in_threadpool(service.entrainer, "MANUEL")
        except EntrainementEnCours as e:
            raise HTTPException(409, str(e))

    @app.get("/api/ia/risques", dependencies=[Depends(exiger(*LECTURE_RISQUES))])
    def risques(limite: int = Query(20, ge=1, le=200)):
        return service.risques(limite)

    @app.get("/api/ia/porteurs/{code}", dependencies=[Depends(exiger(*LECTURE_PORTEUR))])
    def porteur(code: str):
        p = service.porteur(code)
        if p is None:
            raise HTTPException(404, f"Aucune prédiction pour {code}")
        return p

    @app.post("/api/ia/assistant", dependencies=[Depends(exiger(*LECTURE_PORTEUR))])
    def interroger_assistant(demande: QuestionAssistant):
        """Assistant documentaire (RAG) : {reponse, sources, phrasesCles, mode « genere » | « extraits »}."""
        if assistant is None:
            raise HTTPException(503, "Assistant documentaire indisponible")
        question = demande.question.strip()
        if len(question) < 3:
            raise HTTPException(422, "Question trop courte")
        contexte = None
        if demande.codePorteur:
            p = service.porteur(demande.codePorteur)
            if p:
                contexte = f"{demande.codePorteur} : {p.get('autonomieExplication', '')} {p.get('risqueExplication', '')}".strip()
        return assistant.repondre(question, contexte, demande.codePorteur)

    @app.get("/api/ia/assistant/documents", dependencies=[Depends(exiger(*LECTURE_DOCUMENTS))])
    def lister_documents():
        if base is None:
            raise HTTPException(503, "Base de connaissances indisponible")
        return base.lister()

    @app.post("/api/ia/assistant/documents", status_code=201, dependencies=[Depends(exiger("ADMIN"))])
    def ajouter_document(document: DocumentEntrant):
        if base is None:
            raise HTTPException(503, "Base de connaissances indisponible")
        try:
            return base.ajouter(document.nom, document.contenu, document.titre)
        except DocumentInvalide as e:
            raise HTTPException(422, str(e))
        except DocumentExistant:
            raise HTTPException(409, "Un document portant ce nom existe déjà : supprimez-le d'abord")

    @app.delete("/api/ia/assistant/documents/{identifiant}", status_code=204, dependencies=[Depends(exiger("ADMIN"))])
    def supprimer_document(identifiant: int):
        if base is None:
            raise HTTPException(503, "Base de connaissances indisponible")
        if not base.supprimer(identifiant):
            raise HTTPException(404, "Document introuvable")
        return Response(status_code=204)

    return app
