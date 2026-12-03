import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { DomaineControle, HistoriqueEquipement, Intervention, NouvelleIntervention, NouvelEquipement, PieceRemplacee, Priorite, ResultatControle, StatutIntervention, Technicien, PieceUtilisee } from '../modeles';

export interface FiltresInterventions {
  statut?: StatutIntervention | null;
  technicien?: string | null;
  priorite?: Priorite | null;
  porteur?: string | null;
  /** Jour prévu (AAAA-MM-JJ) : lecture directe de ce jour, sans la fenêtre des interventions récentes. */
  datePrevue?: string | null;
}

/**
 * Accès au service Interventions (BF7) via la gateway (/api/interventions). Le serveur ne renvoie que les
 * interventions du périmètre de l'utilisateur (les siennes pour un technicien, celles de sa filiale pour un responsable).
 */
@Injectable({ providedIn: 'root' })
export class InterventionsService {
  private readonly http = inject(HttpClient);

  lister(filtres: FiltresInterventions = {}): Observable<Intervention[]> {
    let params = new HttpParams();
    for (const [cle, valeur] of Object.entries(filtres)) {
      if (valeur) {
        params = params.set(cle, valeur);
      }
    }
    return this.http.get<Intervention[]>('/api/interventions', { params });
  }

  historiqueEquipements(porteur?: string | null): Observable<HistoriqueEquipement[]> {
    let params = new HttpParams();
    if (porteur) params = params.set('porteur', porteur);
    return this.http.get<HistoriqueEquipement[]>('/api/interventions/equipements', { params });
  }

  installerEquipement(demande: NouvelEquipement): Observable<unknown> {
    return this.http.post('/api/interventions/equipements', demande);
  }

  creer(demande: NouvelleIntervention): Observable<Intervention> {
    return this.http.post<Intervention>('/api/interventions', demande);
  }

  assigner(id: number, technicien: string): Observable<Intervention> {
    return this.http.put<Intervention>(`/api/interventions/${id}/technicien`, { technicien });
  }

  demarrer(id: number): Observable<Intervention> {
    return this.http.post<Intervention>(`/api/interventions/${id}/demarrer`, null);
  }

  terminer(id: number, rapport: string, resultatsControle: Partial<Record<DomaineControle, ResultatControle>> = {},
           piecesRemplacees: Partial<Record<DomaineControle, PieceRemplacee>> = {},
           piecesUtilisees: PieceUtilisee[] = []): Observable<Intervention> {
    return this.http.post<Intervention>(`/api/interventions/${id}/terminer`,
      { rapport, resultatsControle, piecesRemplacees, piecesUtilisees });
  }

  annuler(id: number, motif: string | null): Observable<Intervention> {
    return this.http.post<Intervention>(`/api/interventions/${id}/annuler`, { motif });
  }

  /** Comptes actifs ayant le rôle TECHNICIEN (service Utilisateurs, ADMIN et OPERATEUR). */
  techniciens(): Observable<Technicien[]> {
    return this.http.get<Technicien[]>('/api/utilisateurs/techniciens');
  }
}

/** Message d'erreur lisible (champ « detail » des réponses ProblemDetail). */
export function messageErreurIntervention(e: unknown): string {
  const reponse = e as { status?: number; error?: { detail?: string } } | null;
  if (reponse?.error?.detail) {
    return reponse.error.detail;
  }
  return reponse?.status === 0 || (reponse?.status ?? 0) >= 502
    ? 'Le service Interventions ne répond pas.'
    : 'Action impossible.';
}
