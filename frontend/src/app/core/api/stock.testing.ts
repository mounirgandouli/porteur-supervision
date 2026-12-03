import { Observable, of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { MouvementStock, PieceStock } from '../modeles';

export const piece = (reference: string, libelle: string, quantite: number, seuilMinimal: number): PieceStock =>
  ({ reference, libelle, quantite, seuilMinimal, stockBas: quantite <= seuilMinimal });

/** Doublure de StockService pour les tests : un stock en mémoire, les appels sont consignés. */
export function stockDeTest(pieces: PieceStock[] = [], mouvements: MouvementStock[] = []) {
  const appels: string[] = [];
  return {
    appels,
    pieces: (): Observable<PieceStock[]> => of(pieces.map((p) => ({ ...p }))),
    mouvements: (): Observable<MouvementStock[]> => of(mouvements),
    reapprovisionner: (reference: string, quantite: number): Observable<PieceStock> => {
      appels.push(`reapprovisionner ${reference} ${quantite}`);
      const p = pieces.find((x) => x.reference === reference);
      if (!p) { return throwError(() => new HttpErrorResponse({ status: 409 })); }
      p.quantite += quantite;
      p.stockBas = p.quantite <= p.seuilMinimal;
      return of({ ...p });
    },
  };
}
