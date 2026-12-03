import { Observable, of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { DocumentConnaissance, PredictionPorteur, ReponseAssistant } from '../modeles';

/** Doublure d'IaService pour les tests : aucune prédiction par défaut (404), sans HTTP. */
export function iaDeTest(predictions: PredictionPorteur[] = [], assistant: ReponseAssistant | 'erreur' = 'erreur') {
  return {
    risques: (): Observable<PredictionPorteur[]> => of(predictions),
    porteur: (code: string): Observable<PredictionPorteur> => {
      const p = predictions.find((x) => x.porteurCode === code);
      return p ? of(p) : throwError(() => new HttpErrorResponse({ status: 404 }));
    },
    interroger: (): Observable<ReponseAssistant> =>
      assistant === 'erreur' ? throwError(() => new HttpErrorResponse({ status: 503 })) : of(assistant),
    documents: (): Observable<DocumentConnaissance[]> => of([]),
    ajouterDocument: (): Observable<DocumentConnaissance> => throwError(() => new HttpErrorResponse({ status: 503 })),
    supprimerDocument: (): Observable<void> => of(undefined),
    modeles: () => throwError(() => new HttpErrorResponse({ status: 404 })),
    reentrainer: () => throwError(() => new HttpErrorResponse({ status: 404 })),
  };
}
