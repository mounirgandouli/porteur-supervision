import { Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { EtatModelesIA } from '../../core/modeles';
import { IaService } from '../../core/api/ia.service';
import { AssistantIaComponent } from './assistant-ia.component';

/** Deux validations indépendantes ; ajustement final sur toutes les issues observables. */
@Component({
  selector: 'app-ia', standalone: true, imports: [DatePipe, DecimalPipe, AssistantIaComponent],
  template: `
    <header class="barre">
      <h1>IA prédictive</h1>
      <button type="button" class="principal" (click)="reentrainer()" [disabled]="enCours()">{{ enCours() ? 'Entraînement…' : 'Réentraîner' }}</button>
    </header>
    @if (erreur()) { <p role="alert" class="erreur">{{ erreur() }}</p> }
    <app-assistant-ia [choixPorteur]="true" />
    @if (etat(); as e) {
      <section class="resume">
        <div class="carte-resume"><span class="etiquette">Dernier entraînement</span>
          <strong>{{ e.entraineLe | date: 'dd/MM/yyyy HH:mm' }}</strong><span class="petit">{{ e.source }}</span></div>
        <div class="carte-resume"><span class="etiquette">Lignes d'entraînement</span>
          <strong>{{ e.lignes }}</strong><span class="petit">lignes</span></div>
        @if (premiereEvaluation(e); as m) {
          <div class="carte-resume"><span class="etiquette">Anomalies</span>
            <strong>F1 {{ (m.anomalies.f1 | number: '1.2-2') ?? '—' }}</strong>
            <span class="petit">précision {{ (m.anomalies.precision | number: '1.2-2') ?? '—' }} · rappel {{ (m.anomalies.rappel | number: '1.2-2') ?? '—' }}</span></div>
          <div class="carte-resume"><span class="etiquette">Risque de panne</span>
            <strong>F1 {{ (m.risque.f1 | number: '1.2-2') ?? '—' }}</strong>
            <span class="petit">précision {{ (m.risque.precision | number: '1.2-2') ?? '—' }} · rappel {{ (m.risque.rappel | number: '1.2-2') ?? '—' }}</span></div>
          <div class="carte-resume"><span class="etiquette">Autonomie batterie</span>
            <strong>MAE {{ (m.autonomie.mae_h | number: '1.2-2') ?? '—' }} h</strong>
            <span class="petit">régression linéaire {{ (m.autonomie.mae_lineaire_h | number: '1.2-2') ?? '—' }} h</span></div>
        }
      </section>
      <p class="petit">Entraînement : {{ e.entraineLe | date: 'dd/MM/yyyy HH:mm:ss' }} · {{ e.source }} · {{ e.lignes }} lignes.</p>
      <p class="petit">Données synthétiques et simulation en fonctionnement, sans matériel réel.
        Autonomie : heures simulées avant 20 % de batterie, plafonnées à 24 h.
        Risque : score de panne dans l'heure simulée suivante, sans calibration.</p>
      @for (v of e.metriques.evaluations ?? []; track v.origine + v.protocole) {
        <details class="bloc">
          <summary>{{ v.protocole === 'chronologique' ? 'Évaluation chronologique' : 'Évaluation sur Porteurs exclus' }}
            · {{ v.origine === 'SYNTHETIQUE' ? 'Données synthétiques' : 'Simulation en fonctionnement' }}</summary>
          <p>{{ v.statut }} {{ v.raison }}</p>
          @if (v.apprentissage; as a) {
            <p>Apprentissage : {{ a.lignes }} lignes, {{ a.porteurs }} Porteurs, {{ a.anomalies }} mesures anormales,
              {{ a.evenementsPanne }} débuts de panne, {{ a.fenetresAvecPanne }} fenêtres avec panne.
              Issues observables : {{ a.autonomiesObservables }} autonomie / {{ a.risquesObservables }} risque.</p>
            <p>Période simulée : {{ (a.periodeSimuleeH?.[0] | number: '1.1-1') ?? '—' }} à {{ (a.periodeSimuleeH?.[1] | number: '1.1-1') ?? '—' }} h.
              @if (a.periodeReelleEpochS; as r) { Période réelle : {{ r[0] * 1000 | date: 'dd/MM/yyyy HH:mm:ss' }} à {{ r[1] * 1000 | date: 'dd/MM/yyyy HH:mm:ss' }}. }</p>
          }
          @if (v.test; as t) {
            <p>Test : {{ t.lignes }} lignes, {{ t.porteurs }} Porteurs, {{ t.anomalies }} mesures anormales,
              {{ t.evenementsPanne }} débuts de panne, {{ t.fenetresAvecPanne }} fenêtres avec panne.
              Issues observables : {{ t.autonomiesObservables }} autonomie / {{ t.risquesObservables }} risque.</p>
            <p>Période simulée : {{ (t.periodeSimuleeH?.[0] | number: '1.1-1') ?? '—' }} à {{ (t.periodeSimuleeH?.[1] | number: '1.1-1') ?? '—' }} h.
              @if (t.periodeReelleEpochS; as r) { Période réelle : {{ r[0] * 1000 | date: 'dd/MM/yyyy HH:mm:ss' }} à {{ r[1] * 1000 | date: 'dd/MM/yyyy HH:mm:ss' }}. }</p>
          }
          @if (v.metriques; as m) {
            <table><thead><tr><th>Fonction</th><th>Précision</th><th>Rappel</th><th>F1 / MAE</th></tr></thead><tbody>
              <tr><td>Anomalies</td><td>{{ (m.anomalies.precision | number: '1.3-3') ?? '—' }}</td><td>{{ (m.anomalies.rappel | number: '1.3-3') ?? '—' }}</td><td>{{ (m.anomalies.f1 | number: '1.3-3') ?? '—' }}</td></tr>
              <tr><td>Risque</td><td>{{ (m.risque.precision | number: '1.3-3') ?? '—' }}</td><td>{{ (m.risque.rappel | number: '1.3-3') ?? '—' }}</td><td>{{ (m.risque.f1 | number: '1.3-3') ?? '—' }}</td></tr>
              <tr><td>Autonomie</td><td colspan="3">MAE : {{ (m.autonomie.mae_h | number: '1.3-3') ?? '—' }} h simulées ; régression linéaire : {{ (m.autonomie.mae_lineaire_h | number: '1.3-3') ?? '—' }} h simulées.</td></tr>
            </tbody></table>
          }
          <p class="petit">{{ v.limites }}</p>
        </details>
      } @empty { <p>Évaluation indisponible : ancien modèle, réentraînement nécessaire.</p> }
      <h2>Importances globales des variables</h2>
      <p class="petit">Les explications décrivent des facteurs observés. Les importances globales ne prouvent aucune causalité.</p>
      @for (famille of ['anomalies', 'autonomie', 'risque']; track famille) {
        <h3>{{ famille }}</h3>
        @for (v of importances(e, famille); track v.variable) { <p>{{ v.libelle }} : {{ (v.importance | number: '1.3-3') ?? '—' }}</p> }
      }
      <h2>Historique des entraînements</h2>
      @for (h of e.historique; track h.entraineLe) {
        <p>{{ h.entraineLe | date: 'dd/MM/yyyy HH:mm:ss' }} · {{ h.source }} · {{ h.lignes }} lignes.
          {{ h.metriques.evaluations ? 'Validations séparées conservées.' : 'Ancienne validation aléatoire : scores non comparables.' }}</p>
      }
    }
  `,
  styles: [`
    :host { display: block; }
    .barre { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
    h1 { margin: 0; font-size: 24px; font-weight: 600; }
    h2 { font-size: 16px; margin: 24px 0 8px; }
    h3 { font-size: 14px; margin: 12px 0 4px; text-transform: capitalize; }
    p { margin: 6px 0; }
    .petit { color: var(--texte-discret); font-size: 12px; }
    .erreur { padding: 10px 14px; border-radius: 8px; background: color-mix(in srgb, var(--panne) 10%, transparent); color: var(--panne); }
    .resume { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 12px; margin-bottom: 16px; }
    .carte-resume { display: flex; flex-direction: column; gap: 4px; padding: 16px; background: var(--surface);
      border: 1px solid var(--bordure); border-radius: 10px; box-shadow: var(--ombre-carte); }
    .carte-resume strong { font-size: 24px; font-weight: 600; color: var(--texte); }
    .etiquette { font-size: 12px; text-transform: uppercase; letter-spacing: .04em; color: var(--texte-discret); }
    .bloc { margin: 12px 0; background: var(--surface); border: 1px solid var(--bordure); border-radius: 10px; padding: 12px 16px; }
    .bloc summary { cursor: pointer; font-weight: 600; color: var(--texte); }
    .bloc p { font-size: 13px; color: var(--texte-discret); }
    table { width: 100%; text-align: left; border-collapse: collapse; margin: 8px 0; }
    th { background: var(--entete-tableau); font-size: 12px; color: var(--texte-discret); }
    th, td { padding: 8px 10px; border-bottom: 1px solid var(--bordure); }
    button.principal { font: 600 14px var(--police); padding: 8px 16px; border-radius: 8px; border: 1px solid var(--accent);
      background: var(--accent); color: var(--accent-fonce); cursor: pointer; }
  `],
})
export class IaComponent {
  private readonly ia = inject(IaService);
  readonly etat = signal<EtatModelesIA | null>(null);
  readonly enCours = signal(false);
  readonly erreur = signal<string | null>(null);
  constructor() {
    this.ia.modeles().subscribe({next: e => this.etat.set(e), error: () => this.erreur.set('Service IA injoignable.')});
  }
  premiereEvaluation(e: EtatModelesIA) { return (e.metriques.evaluations ?? []).find((v) => v.metriques)?.metriques ?? null; }
  importances(e: EtatModelesIA, famille: string) { return e.importances[famille as keyof EtatModelesIA['importances']]; }
  reentrainer(): void {
    this.enCours.set(true); this.erreur.set(null);
    this.ia.reentrainer().subscribe({
      next: e => { this.etat.set(e); this.enCours.set(false); },
      error: () => { this.erreur.set('Réentraînement impossible.'); this.enCours.set(false); },
    });
  }
}
