import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { DocumentConnaissance, EtatModelesIA, PredictionPorteur, ReponseAssistant } from '../modeles';

/** Accès au service IA (BF8) via la gateway : prédictions, Porteurs à risque, modèles (ADMIN). */
@Injectable({ providedIn: 'root' })
export class IaService {
  private readonly http = inject(HttpClient);

  /** Porteurs triés par risque décroissant (ADMIN, OPERATEUR, DIRECTION). */
  risques(limite = 10): Observable<PredictionPorteur[]> {
    return this.http.get<PredictionPorteur[]>('/api/ia/risques', { params: { limite } });
  }

  /** Dernière prédiction d'un Porteur et ses anomalies récentes (+ TECHNICIEN). */
  porteur(code: string): Observable<PredictionPorteur> {
    return this.http.get<PredictionPorteur>(`/api/ia/porteurs/${encodeURIComponent(code)}`);
  }

  /** Question à l'assistant documentaire (RAG) ; la clé Gemini reste côté serveur. */
  interroger(question: string, codePorteur?: string): Observable<ReponseAssistant> {
    return this.http.post<ReponseAssistant>('/api/ia/assistant', { question, codePorteur: codePorteur || undefined });
  }

  /** Base de connaissances (ADMIN, OPERATEUR). */
  documents(): Observable<DocumentConnaissance[]> {
    return this.http.get<DocumentConnaissance[]>('/api/ia/assistant/documents');
  }

  /** Ajout d'un document Markdown ou texte (ADMIN) ; refus 409 si le nom existe, 422 si le contenu est invalide. */
  ajouterDocument(nom: string, contenu: string, titre?: string): Observable<DocumentConnaissance> {
    return this.http.post<DocumentConnaissance>('/api/ia/assistant/documents', { nom, contenu, titre: titre || undefined });
  }

  supprimerDocument(id: number): Observable<void> {
    return this.http.delete<void>(`/api/ia/assistant/documents/${id}`);
  }

  modeles(): Observable<EtatModelesIA> {
    return this.http.get<EtatModelesIA>('/api/ia/modeles');
  }

  reentrainer(): Observable<EtatModelesIA> {
    return this.http.post<EtatModelesIA>('/api/ia/modeles/entrainement', {});
  }
}
