import { Component, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, of, switchMap, timer } from 'rxjs';
import { PredictionPorteur, couleurRisque, texteAutonomie, predictionPerimee } from '../../core/modeles';
import { DatePipe } from '@angular/common';
import { IaService } from '../../core/api/ia.service';

const PERIODE_MS = 5000;

/** « Porteurs à risque » (BF8) : les Porteurs triés par score de risque de l'IA ; un clic ouvre la fiche. */
@Component({
  selector: 'app-porteurs-a-risque',
  standalone: true,
  imports: [DatePipe],
  template: `
    <h2>Porteurs à risque <span class="discret">(IA)</span></h2>
    @if (erreur()) {
      <p class="discret">Service IA injoignable.</p>
    } @else if (liste().length === 0) {
      <p class="discret">Pas encore de prédiction.</p>
    } @else {
      <ol>
        @for (p of liste(); track p.porteurCode) {
          <li>
            <button type="button" (click)="porteur.emit(p.porteurCode)" [title]="p.explication">
              <span class="score" [style.--c]="couleur(p.risque)">{{ p.risque }}</span>
              <span class="code">{{ p.porteurCode }} {{ perimee(p) ? '· Prédiction périmée (historique)' : '' }}</span>
              <span class="discret">{{ p.ville }} · {{ autonomie(p.autonomieH) }}</span>
              <span class="explication">{{ p.explication }}</span>
              <span class="discret">Dernière mesure : {{ (p.mesureLe ?? p.horodatage) | date: 'dd/MM HH:mm:ss' }}
                · Calcul : {{ p.calculeeLe | date: 'dd/MM HH:mm:ss' }}</span>
            </button>
          </li>
        }
      </ol>
    }
  `,
  styles: [`
    h2 { margin: 0 0 8px; font-size: 16px; }
    ol { margin: 0; padding: 0; list-style: none; display: flex; flex-direction: column; gap: 4px; }
    button { width: 100%; text-align: left; font: inherit; border: 0; background: none; padding: 8px; border-radius: 8px;
             cursor: pointer; display: grid; grid-template-columns: 44px 1fr; column-gap: 8px; }
    button:hover { background: var(--survol); }
    .score { grid-row: span 4; align-self: start; text-align: center; font-weight: 700; padding: 4px 0; border-radius: 6px;
             color: var(--c); background: color-mix(in srgb, var(--c) 15%, transparent); border: 1px solid color-mix(in srgb, var(--c) 35%, transparent); font-variant-numeric: tabular-nums; }
    button > :not(.score) { grid-column: 2; }
    .code { font-weight: 600; color: var(--texte); }
    .discret { color: var(--texte-discret); font-size: 12px; font-weight: 400; }
    .explication { font-size: 12px; color: var(--texte-discret); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  `],
})
export class PorteursARisqueComponent {
  readonly limite = input(8);
  readonly porteur = output<string>();

  private readonly ia = inject(IaService);
  readonly liste = signal<PredictionPorteur[]>([]);
  readonly erreur = signal(false);
  readonly couleur = couleurRisque;
  readonly autonomie = texteAutonomie;
  readonly perimee = predictionPerimee;

  constructor() {
    timer(0, PERIODE_MS)
      .pipe(
        switchMap(() => this.ia.risques(this.limite()).pipe(catchError(() => {
          this.erreur.set(true);
          return of(null);
        }))),
        takeUntilDestroyed(),
      )
      .subscribe((l) => {
        if (l) {
          this.erreur.set(false);
          this.liste.set(l);
        }
      });
  }
}
