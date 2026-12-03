import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { DemandeDeplacement, Deplacement, FicheParc, ModificationPorteur, NouveauPorteur, PorteurCree } from '../modeles';

/** Accès à l'API du service Parc (via le proxy /api/parc). */
@Injectable({ providedIn: 'root' })
export class ParcService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/parc/porteurs';

  lister(inclureRetires: boolean): Observable<FicheParc[]> {
    const params = new HttpParams().set('inclureRetires', inclureRetires);
    return this.http.get<FicheParc[]>(this.base, { params });
  }

  deplacements(code: string): Observable<Deplacement[]> {
    return this.http.get<Deplacement[]>(`${this.url(code)}/deplacements`);
  }

  ajouter(porteur: NouveauPorteur): Observable<PorteurCree> {
    return this.http.post<PorteurCree>(this.base, porteur);
  }

  modifier(code: string, modification: ModificationPorteur): Observable<FicheParc> {
    return this.http.put<FicheParc>(this.url(code), modification);
  }

  deplacer(code: string, demande: DemandeDeplacement): Observable<Deplacement> {
    return this.http.post<Deplacement>(`${this.url(code)}/deplacements`, demande);
  }

  mettreEnMaintenance(code: string, motif: string): Observable<FicheParc> {
    return this.http.post<FicheParc>(`${this.url(code)}/maintenance`, { motif });
  }

  terminerMaintenance(code: string): Observable<FicheParc> {
    return this.http.delete<FicheParc>(`${this.url(code)}/maintenance`);
  }

  retirer(code: string, motif: string): Observable<FicheParc> {
    return this.http.post<FicheParc>(`${this.url(code)}/retrait`, { motif });
  }

  supprimer(code: string): Observable<void> {
    return this.http.delete<void>(this.url(code));
  }

  private url(code: string): string {
    return `${this.base}/${encodeURIComponent(code)}`;
  }
}

/** Message lisible à partir d'une erreur HTTP (le service Parc renvoie un ProblemDetail avec « detail »). */
export function messageErreur(erreur: unknown): string {
  if (erreur instanceof HttpErrorResponse) {
    const detail = erreur.error?.detail;
    if (typeof detail === 'string' && detail) {
      return detail;
    }
    if (erreur.status === 0 || erreur.status >= 502) {
      return 'Le service Parc ne répond pas (port 8083).';
    }
    return `Erreur ${erreur.status} : ${erreur.statusText}`;
  }
  return 'Erreur inattendue.';
}
