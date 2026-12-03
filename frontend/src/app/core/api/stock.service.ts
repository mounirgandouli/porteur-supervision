import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { MouvementStock, PieceStock } from '../modeles';

/** Stock des pièces de rechange (service Interventions, via la gateway sous /api/interventions/stock). */
@Injectable({ providedIn: 'root' })
export class StockService {
  private readonly http = inject(HttpClient);

  /** Pièces et état du stock (ADMIN, OPERATEUR, DIRECTION, TECHNICIEN). */
  pieces(): Observable<PieceStock[]> {
    return this.http.get<PieceStock[]>('/api/interventions/stock');
  }

  /** Réapprovisionnement (ADMIN, OPERATEUR) : la quantité s'AJOUTE au stock. */
  reapprovisionner(reference: string, quantite: number): Observable<PieceStock> {
    return this.http.put<PieceStock>(`/api/interventions/stock/${encodeURIComponent(reference)}`, { quantite });
  }

  /** Derniers mouvements (sorties par intervention, réapprovisionnements). */
  mouvements(limite = 20): Observable<MouvementStock[]> {
    return this.http.get<MouvementStock[]>('/api/interventions/stock/mouvements', { params: { limite } });
  }
}
