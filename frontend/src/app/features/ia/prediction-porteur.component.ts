import { Component, inject, input, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, of, switchMap, timer } from 'rxjs';
import { LIBELLES_METRIQUE_IA, PredictionPorteur, couleurRisque, texteAutonomie, predictionPerimee } from '../../core/modeles';
import { IaService } from '../../core/api/ia.service';

const PERIODE_MS = 5000;

/**
 * Prédiction de l'IA pour un Porteur (BF8) : autonomie prévue, score de risque, anomalies récentes, chacun avec son
 * explication. Utilisé dans la fiche d'un Porteur (supervision) et dans les interventions du technicien.
 */
@Component({
  selector: 'app-prediction-porteur',
  standalone: true,
  imports: [DatePipe, RouterLink],
  template: `
    <section class="ia" aria-label="Prédiction de l'IA">
      @if (compact()) {
        <h4>Prédiction IA</h4>
      } @else {
        <h3>Prédiction IA</h3>
      }
      @if (prediction(); as p) {
        <p class="discret">{{ perimee(p) ? 'Prédiction périmée — valeurs historiques' : 'Prédiction actuelle' }}.
          Dernière mesure : {{ (p.mesureLe ?? p.horodatage) | date: 'dd/MM/yyyy HH:mm:ss' }}.
          Calcul : {{ p.calculeeLe | date: 'dd/MM/yyyy HH:mm:ss' }}.</p>
        <div class="chiffres">
          <div><span class="libelle">Autonomie prévue</span><strong>{{ autonomie(p.autonomieH) }}</strong></div>
          <div><span class="libelle">Risque de panne (1 h)</span>
            <strong [style.color]="couleur(p.risque)">{{ p.risque }}/100</strong></div>
        </div>
        <p class="explication">{{ p.autonomieExplication }}</p>
        <p class="explication">{{ p.risqueExplication }}</p>
        <p class="discret">Autonomie : temps estimé avant 20 % de batterie, en heures simulées (plafond 24 h).
          Risque : score du modèle non calibré. Explications : facteurs observés et importances globales, sans preuve de causalité.</p>
        @if (p.maintenance; as m) {
          <section class="maintenance" aria-label="Aide à la maintenance préventive">
            <h4>Aide à la maintenance préventive · {{ libelleNiveau(m.niveau) }}</h4>
            <p><strong>Action suggérée :</strong> {{ libelleAction(m.action) }} · domaine {{ m.domaine }}.</p>
            <ul class="facteurs">
              @for (facteur of m.facteurs; track facteur) { <li>{{ facteur }}</li> }
            </ul>
            <p class="discret">{{ m.limites }} La décision finale revient à l’équipe.</p>
            @if (!compact() && m.niveau !== 'INDETERMINE' && m.action !== 'SURVEILLER') {
              <a class="action" [routerLink]="['/interventions']" [queryParams]="paramsIntervention(p, m.domaine)">Préparer une intervention préventive</a>
            }
          </section>
        }
        @if (!compact() && (p.anomaliesRecentes ?? []).length > 0) {
          <h4>Anomalies récentes</h4>
          <ul class="anomalies">
            @for (a of p.anomaliesRecentes!.slice(0, 5); track a.debut) {
              <li>
                <span class="metrique">{{ libelles[a.metrique] }}</span>
                {{ a.explication }}
                <span class="discret">{{ a.debut | date: 'HH:mm:ss' }}{{ a.enCours ? ' · en cours' : '' }}</span>
              </li>
            }
          </ul>
        }
      } @else {
        <p class="discret">{{ indisponible() }}</p>
      }
    </section>
  `,
  styles: [`
    .ia { margin-top: 16px; }
    h3 { margin: 20px 0 8px; font-size: 14px; text-transform: uppercase; letter-spacing: .04em; color: var(--texte-discret); }
    h4 { margin: 10px 0 4px; font-size: 13px; }
    .chiffres { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
    .chiffres div { border-top: 1px solid var(--bordure); padding-top: 6px; display: flex; flex-direction: column; }
    .libelle { font-size: 12px; color: var(--texte-discret); }
    strong { font-variant-numeric: tabular-nums; }
    .explication { margin: 6px 0 0; font-size: 13px; }
    .anomalies { margin: 0; padding: 0; list-style: none; font-size: 13px; display: flex; flex-direction: column; gap: 4px; }
    .metrique { font-weight: 600; margin-right: 4px; }
    .discret { color: var(--texte-discret); font-size: 12px; margin: 0; }
    .maintenance { margin-top: 12px; padding: 10px; border: 1px solid var(--bordure); border-radius: 6px; }
    .maintenance h4 { margin-top: 0; }
    .facteurs { margin: 4px 0; padding-left: 20px; font-size: 13px; }
    .action { display: inline-block; margin-top: 8px; }
  `],
})
export class PredictionPorteurComponent {
  readonly code = input.required<string>();
  /** Sans la liste des anomalies (technicien : l'essentiel pour savoir quoi vérifier). */
  readonly compact = input(false);

  private readonly ia = inject(IaService);
  readonly prediction = signal<PredictionPorteur | null>(null);
  readonly indisponible = signal('Prédiction en cours de calcul…');
  readonly libelles = LIBELLES_METRIQUE_IA;
  readonly autonomie = texteAutonomie;
  readonly couleur = couleurRisque;
  readonly perimee = predictionPerimee;
  readonly libelleNiveau = (niveau: string): string => ({ FAIBLE: 'Faible', MOYEN: 'Moyen', ELEVE: 'Élevé', INDETERMINE: 'Indéterminé' }[niveau] ?? niveau);
  readonly libelleAction = (action: string): string => ({ SURVEILLER: 'Surveiller', INSPECTER: 'Inspecter',
    PLANIFIER_INTERVENTION: 'Planifier une intervention', ACTUALISER_MESURES: 'Actualiser les mesures' }[action] ?? action);

  paramsIntervention(p: PredictionPorteur, domaine: string): Record<string, string> {
    return {
      porteur: p.porteurCode,
      nature: 'PREVENTIVE',
      domaine,
      titre: `Contrôle préventif suggéré · ${domaine}`,
      description: `Recommandation indicative BF8 : ${p.maintenance?.facteurs.join('; ') ?? p.explication}. Vérifier les mesures sur site et consigner le résultat.`,
      priorite: p.maintenance?.niveau === 'ELEVE' ? 'HAUTE' : 'NORMALE',
    };
  }

  constructor() {
    toObservable(this.code)
      .pipe(
        switchMap((code) => {
          this.prediction.set(null);
          return timer(0, PERIODE_MS).pipe(
            switchMap(() => this.ia.porteur(code).pipe(catchError((e) => {
              this.indisponible.set(e?.status === 404 ? 'Pas encore de prédiction pour ce Porteur.' : 'Service IA injoignable.');
              return of(null);
            }))),
          );
        }),
        takeUntilDestroyed(),
      )
      .subscribe((p) => this.prediction.set(p));
  }
}
