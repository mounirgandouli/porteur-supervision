import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { IaService } from '../../core/api/ia.service';
import { IaComponent } from './ia.component';

describe('IaComponent : métriques absentes', () => {
  it('affiche « — » pour une métrique nulle au lieu d\'une cellule vide', () => {
    const etat = {
      entraineLe: '2026-11-18T16:45:50Z', source: 'test', lignes: 10, importances: { anomalies: [], autonomie: [], risque: [] },
      metriques: {
        evaluations: [{
          origine: 'SYNTHETIQUE', protocole: 'chronologique', statut: 'disponible', raison: null,
          apprentissage: { periodeSimuleeH: [0, 1], periodeReelleEpochS: null }, test: { periodeSimuleeH: [1, 2], periodeReelleEpochS: null },
          metriques: {
            anomalies: { precision: null, rappel: null, f1: null }, risque: { precision: null, rappel: null, f1: null },
            autonomie: { mae_h: null, mae_lineaire_h: null },
          },
        }],
      },
    };
    TestBed.configureTestingModule({
      imports: [IaComponent],
      providers: [{ provide: IaService, useValue: { modeles: () => of(etat as never), reentrainer: () => of(etat as never) } }],
    });
    const fixture = TestBed.createComponent(IaComponent);
    fixture.detectChanges();
    const texte = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texte).toContain('MAE : — h simulées ; régression linéaire : — h simulées');
    const ligne = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('tr'))
      .find((tr) => tr.textContent?.startsWith('Anomalies'));
    expect(ligne?.textContent).toBe('Anomalies———');
  });
});
