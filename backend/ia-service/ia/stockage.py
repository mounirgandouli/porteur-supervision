"""Entraînements stockés (schéma « ia » de la base partagée) : date, métriques, importances et modèles sérialisés.

Au redémarrage, les derniers modèles sont rechargés sans réentraîner. Seuls les 3 derniers gardent leurs modèles
(quelques Mo chacun) ; les métriques de tous les entraînements restent.
"""
import json
import pickle
from datetime import datetime, timezone

from sqlalchemy import (Column, DateTime, ForeignKey, Integer, LargeBinary, MetaData, String, Table, Text, create_engine,
                        delete, desc, func, select, text, update)

from sqlalchemy.pool import StaticPool

from .modeles import VERSION_VARIABLES, Modeles

MODELES_CONSERVES = 3


class Stockage:

    def __init__(self, url: str = "sqlite://"):
        postgres = url.startswith("postgresql")
        if url.startswith("sqlite"):  # tests : une seule base en mémoire partagée par tous les threads
            self._moteur = create_engine(url, poolclass=StaticPool, connect_args={"check_same_thread": False})
        else:
            self._moteur = create_engine(url, pool_pre_ping=True)
        schema = "ia" if postgres else None
        if postgres:
            with self._moteur.begin() as c:
                c.execute(text("CREATE SCHEMA IF NOT EXISTS ia"))
        meta = MetaData(schema=schema)
        self._table = Table(
            "entrainement", meta,
            Column("id", Integer, primary_key=True, autoincrement=True),
            Column("entraine_le", DateTime(timezone=True), nullable=False),
            Column("declencheur", String(32), nullable=False),
            Column("source", String(200), nullable=False),
            Column("lignes", Integer, nullable=False),
            Column("metriques", Text, nullable=False),
            Column("importances", Text, nullable=False),
            Column("modeles", LargeBinary),
        )
        # Base de connaissances de l'assistant : un document (fichier de documentation ou rapport d'intervention) et
        # ses passages découpés par section. « source » est unique : un rejeu remplace, il ne duplique pas.
        self._document = Table(
            "document", meta,
            Column("id", Integer, primary_key=True, autoincrement=True),
            Column("source", String(200), nullable=False, unique=True),
            Column("titre", String(300), nullable=False),
            Column("origine", String(24), nullable=False),  # DOCUMENTATION | RETOUR_EXPERIENCE
            Column("porteur_code", String(40)),
            Column("date_document", DateTime(timezone=True), nullable=False),
        )
        self._passage = Table(
            "passage", meta,
            Column("id", Integer, primary_key=True, autoincrement=True),
            Column("document_id", Integer, ForeignKey(self._document.c.id), nullable=False, index=True),
            Column("ordre", Integer, nullable=False),
            Column("section", String(300), nullable=False),
            Column("texte", Text, nullable=False),
        )
        meta.create_all(self._moteur)

    def enregistrer(self, modeles: Modeles, declencheur: str):
        resume = modeles.resume()
        with self._moteur.begin() as c:
            c.execute(self._table.insert().values(
                entraine_le=modeles.entraine_le, declencheur=declencheur, source=modeles.source, lignes=modeles.lignes,
                metriques=json.dumps(resume["metriques"]), importances=json.dumps(resume["importances"]),
                modeles=pickle.dumps(modeles)))
            anciens = c.execute(select(self._table.c.id).where(self._table.c.modeles.is_not(None))
                                .order_by(desc(self._table.c.id)).offset(MODELES_CONSERVES)).scalars().all()
            if anciens:
                c.execute(update(self._table).where(self._table.c.id.in_(anciens)).values(modeles=None))

    def derniers_modeles(self) -> Modeles | None:
        with self._moteur.connect() as c:
            blob = c.execute(select(self._table.c.modeles).where(self._table.c.modeles.is_not(None))
                             .order_by(desc(self._table.c.id)).limit(1)).scalar()
        if blob is None:
            return None
        try:
            modeles = pickle.loads(blob)
        except Exception:  # version de scikit-learn différente : on réentraînera
            return None
        return modeles if getattr(modeles, "version_variables", None) == VERSION_VARIABLES else None

    def historique(self, limite: int = 10) -> list:
        with self._moteur.connect() as c:
            lignes = c.execute(select(self._table.c.entraine_le, self._table.c.declencheur, self._table.c.source,
                                      self._table.c.lignes, self._table.c.metriques)
                               .order_by(desc(self._table.c.id)).limit(limite)).all()
        return [{
            "entraineLe": (l.entraine_le if l.entraine_le.tzinfo else l.entraine_le.replace(tzinfo=timezone.utc))
            .isoformat().replace("+00:00", "Z"),
            "declencheur": l.declencheur, "source": l.source, "lignes": l.lignes, "metriques": json.loads(l.metriques),
        } for l in lignes]


    # ----- base de connaissances de l'assistant -----
    def nombre_documents(self) -> int:
        with self._moteur.connect() as c:
            return c.execute(select(func.count()).select_from(self._document)).scalar() or 0

    def ajouter_document(self, source: str, titre: str, origine: str, passages: list[tuple[str, str]],
                         porteur_code: str | None = None, date: datetime | None = None, remplacer: bool = False) -> int:
        """Enregistre un document et ses passages (section, texte) en une transaction.

        remplacer=False : lève DocumentExistant si la source existe ; remplacer=True : l'ancienne version est supprimée.
        """
        d = self._document
        with self._moteur.begin() as c:
            ancien = c.execute(select(d.c.id).where(d.c.source == source)).scalar()
            if ancien is not None:
                if not remplacer:
                    raise DocumentExistant(source)
                c.execute(delete(self._passage).where(self._passage.c.document_id == ancien))
                c.execute(delete(d).where(d.c.id == ancien))
            nouveau = c.execute(d.insert().values(
                source=source, titre=titre[:300], origine=origine, porteur_code=porteur_code,
                date_document=date or datetime.now(timezone.utc))).inserted_primary_key[0]
            if passages:
                c.execute(self._passage.insert(), [{"document_id": nouveau, "ordre": i, "section": sec[:300], "texte": txt}
                                                   for i, (sec, txt) in enumerate(passages)])
        return nouveau

    def supprimer_document(self, identifiant: int) -> bool:
        with self._moteur.begin() as c:
            c.execute(delete(self._passage).where(self._passage.c.document_id == identifiant))
            return c.execute(delete(self._document).where(self._document.c.id == identifiant)).rowcount > 0

    def lister_documents(self) -> list[dict]:
        d, p = self._document, self._passage
        with self._moteur.connect() as c:
            lignes = c.execute(select(d, func.count(p.c.id).label("passages")).select_from(d.outerjoin(p, p.c.document_id == d.c.id))
                               .group_by(d.c.id).order_by(desc(d.c.date_document), desc(d.c.id))).all()
        return [_resume(l) for l in lignes]

    def document(self, identifiant: int) -> dict | None:
        d, p = self._document, self._passage
        with self._moteur.connect() as c:
            l = c.execute(select(d, func.count(p.c.id).label("passages")).select_from(d.outerjoin(p, p.c.document_id == d.c.id))
                          .where(d.c.id == identifiant).group_by(d.c.id)).first()
        return _resume(l) if l else None

    def tous_les_passages(self) -> list[dict]:
        d, p = self._document, self._passage
        with self._moteur.connect() as c:
            lignes = c.execute(select(d.c.source, d.c.origine, d.c.porteur_code, d.c.date_document, p.c.section, p.c.texte)
                               .select_from(p.join(d, p.c.document_id == d.c.id)).order_by(d.c.id, p.c.ordre)).all()
        return [{"source": l.source, "origine": l.origine, "porteur": l.porteur_code, "section": l.section,
                 "texte": l.texte,
                 "date": (l.date_document if l.date_document.tzinfo else l.date_document.replace(tzinfo=timezone.utc)).timestamp()}
                for l in lignes]


class DocumentExistant(Exception):
    """Un document de même source est déjà dans la base de connaissances."""


def _resume(l) -> dict:
    date = l.date_document if l.date_document.tzinfo else l.date_document.replace(tzinfo=timezone.utc)
    return {"id": l.id, "source": l.source, "titre": l.titre, "origine": l.origine, "porteurCode": l.porteur_code,
            "passages": l.passages, "date": date.isoformat().replace("+00:00", "Z")}
