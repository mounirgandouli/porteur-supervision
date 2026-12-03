import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';
import { CommandePanne, ConfigurationDemo, DemandePannesGroupe, Mesure, PanneSimulee, Porteur, ResultatPannesGroupe, SeveritePanne, Statistiques } from '../modeles';

/** Accès à l'API du service Télémétrie (via le proxy /api). */
@Injectable({ providedIn: 'root' })
export class SupervisionService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api';

  porteurs(): Observable<Porteur[]> {
    return this.http.get<Porteur[]>(`${this.base}/porteurs`);
  }

  statistiques(): Observable<Statistiques> {
    return this.http.get<Statistiques>(`${this.base}/statistiques`);
  }

  /** Démonstrations : force une panne dans le simulateur (AUCUNE = réparer). La durée réelle de 20 envois dépend de la période du simulateur (configurationDemo). */
  forcerPanne(code: string, panne: PanneSimulee, dureeTicks = 20, severite: SeveritePanne = 'CRITIQUE'): Observable<CommandePanne> {
    return this.http.post<CommandePanne>(`${this.base}/demo/pannes`, { porteurCode: code, panne, dureeTicks, severite });
  }

  /** Période d'envoi du simulateur, plafond des demandes groupées : pas de durée codée en dur dans l'écran. */
  configurationDemo(): Observable<ConfigurationDemo> {
    return this.http.get<ConfigurationDemo>(`${this.base}/demo/configuration`);
  }

  forcerPannesGroupe(demande: DemandePannesGroupe): Observable<ResultatPannesGroupe> {
    return this.http.post<ResultatPannesGroupe>(`${this.base}/demo/pannes/groupe`, demande);
  }

  mesures(code: string, limite = 60): Observable<Mesure[]> {
    const params = new HttpParams().set('limite', limite);
    return this.http.get<Mesure[]>(`${this.base}/porteurs/${encodeURIComponent(code)}/mesures`, { params });
  }
}
