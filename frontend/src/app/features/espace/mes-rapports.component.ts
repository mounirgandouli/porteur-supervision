import { Component, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { ESPACES_FILIALES, titreEspace } from '../../core/auth/permissions';
import { EspacesService } from '../../core/api/espaces.service';
import { FormatExport } from '../../core/api/rapports.service';
import { FiltresRapport, LIBELLES_PERIODE, PeriodeRapport, RapportHebdomadaire } from '../../core/modeles';

function aujourdhui(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/**
 * Rapports d'une filiale : rapport à la demande sur la période choisie (PDF ou Excel) et historique des rapports
 * hebdomadaires générés automatiquement chaque lundi.
 */
@Component({
  selector: 'app-mes-rapports',
  standalone: true,
  imports: [DatePipe],
  template: `
    <div class="barre">
      <div>
        <h1>Mes rapports</h1>
        <p class="discret">{{ titre() }} · rapport écrit, chiffres clés, graphiques et incidents</p>
      </div>
      @if (choixFiliale) {
        <label class="champ">
          Filiale
          <select [value]="filiale()" (change)="changerFiliale($any($event.target).value)">
            @for (f of filiales; track f) {
              <option [value]="f">{{ f }} · {{ titresFiliales[f] }}</option>
            }
          </select>
        </label>
      }
    </div>

    <section class="bloc">
      <h2>Rapport à la demande</h2>
      <div class="ligne">
        <div class="periodes" role="group" aria-label="Période">
          @for (p of periodes; track p) {
            <button type="button" [class.actif]="filtres().periode === p" [attr.aria-pressed]="filtres().periode === p"
                    (click)="choisirPeriode(p)">{{ libellesPeriode[p] }}</button>
          }
        </div>
        @if (filtres().periode === 'PERSONNALISEE') {
          <label class="champ">Du <input type="date" [value]="filtres().debut" (change)="dates($any($event.target).value, null)" /></label>
          <label class="champ">au <input type="date" [value]="filtres().fin" (change)="dates(null, $any($event.target).value)" /></label>
        }
        <button type="button" class="principal" (click)="exporter('pdf')" [disabled]="enCours() !== null">
          {{ enCours() === 'pdf' ? 'Génération…' : 'Télécharger le PDF' }}
        </button>
        <button type="button" (click)="exporter('xlsx')" [disabled]="enCours() !== null">
          {{ enCours() === 'xlsx' ? 'Génération…' : 'Télécharger l\\'Excel' }}
        </button>
      </div>
      @if (message(); as m) {
        <p class="message" role="status">{{ m }}</p>
      }
    </section>

    <section class="bloc">
      <h2>Rapports hebdomadaires</h2>
      <p class="discret">Générés automatiquement chaque lundi à 6 h pour la semaine précédente.</p>
      @if (hebdomadaires().length === 0) {
        <p class="discret">Aucun rapport hebdomadaire pour le moment.</p>
      } @else {
        <table>
          <thead><tr><th>Semaine</th><th>Généré le</th><th></th></tr></thead>
          <tbody>
            @for (r of hebdomadaires(); track r.id) {
              <tr>
                <td>du {{ r.debut | date: 'dd/MM/yyyy' }} au {{ r.fin | date: 'dd/MM/yyyy' }}</td>
                <td>{{ r.genereLe | date: 'dd/MM/yyyy HH:mm' }}</td>
                <td class="telechargements">
                  <button type="button" (click)="telecharger(r, 'pdf')">PDF</button>
                  <button type="button" (click)="telecharger(r, 'xlsx')">Excel</button>
                </td>
              </tr>
            }
          </tbody>
        </table>
      }
    </section>
  `,
  styles: [`
    :host { display: block; }
    .barre { display: flex; justify-content: space-between; align-items: flex-end; flex-wrap: wrap; gap: 12px; margin-bottom: 12px; }
    h1 { margin: 0; font-size: 22px; }
    h2 { margin: 0 0 10px; font-size: 16px; }
    .discret { margin: 4px 0 8px; color: var(--texte-discret); font-size: 13px; }
    .bloc { background: var(--surface); border: 1px solid var(--bordure); border-radius: 10px; padding: 14px 16px; margin-bottom: 14px; }
    .ligne, .periodes { display: flex; flex-wrap: wrap; align-items: flex-end; gap: 8px; }
    .champ { display: flex; flex-direction: column; gap: 2px; font-size: 12px; color: var(--texte-discret); }
    select, input, button { font: inherit; font-size: 13px; padding: 5px 10px; border-radius: 6px;
                            border: 1px solid var(--bordure); background: var(--surface); color: var(--texte); }
    button { cursor: pointer; }
    button:hover:not(:disabled) { background: var(--survol); }
    button.actif { background: var(--accent); color: var(--accent-fonce); border-color: var(--accent); }
    button.principal { background: var(--accent); color: var(--accent-fonce); border-color: var(--accent); font-weight: 600; }
    .message { margin: 10px 0 0; font-size: 13px; }
    table { width: 100%; border-collapse: collapse; font-size: 13px; }
    th { text-align: left; font-weight: 500; color: var(--texte-discret); font-size: 12px; padding: 6px 8px; border-bottom: 1px solid var(--bordure); }
    td { padding: 7px 8px; border-bottom: 1px solid var(--bordure); }
    .telechargements { text-align: right; white-space: nowrap; }
    .telechargements button { margin-left: 6px; }
  `],
})
export class MesRapportsComponent {
  private readonly api = inject(EspacesService);
  private readonly router = inject(Router);
  readonly auth = inject(AuthService);

  readonly periodes: PeriodeRapport[] = ['AUJOURDHUI', 'SEPT_JOURS', 'TRENTE_JOURS', 'PERSONNALISEE'];
  readonly libellesPeriode = LIBELLES_PERIODE;
  readonly filiales = Object.keys(ESPACES_FILIALES);
  readonly titresFiliales = ESPACES_FILIALES;
  readonly choixFiliale = !this.auth.utilisateur()?.filiale;

  readonly filiale = signal<string | null>(null);
  readonly filtres = signal<FiltresRapport>({ periode: 'SEPT_JOURS', debut: aujourdhui(), fin: aujourdhui() });
  readonly hebdomadaires = signal<RapportHebdomadaire[]>([]);
  readonly enCours = signal<FormatExport | null>(null);
  readonly message = signal<string | null>(null);

  constructor() {
    const parametre = inject(ActivatedRoute).snapshot.queryParamMap.get('filiale');
    if (this.choixFiliale) {
      this.filiale.set(parametre && ESPACES_FILIALES[parametre] ? parametre : 'TPUB');
    }
    this.chargerHistorique();
  }

  titre(): string {
    return titreEspace(this.filiale() ?? this.auth.utilisateur()?.filiale);
  }

  changerFiliale(f: string): void {
    this.filiale.set(f);
    this.router.navigate([], { queryParams: { filiale: f }, replaceUrl: true });
    this.chargerHistorique();
  }

  choisirPeriode(p: PeriodeRapport): void {
    this.filtres.update((f) => ({ ...f, periode: p }));
  }

  dates(debut: string | null, fin: string | null): void {
    this.filtres.update((f) => ({ ...f, debut: debut ?? f.debut, fin: fin ?? f.fin }));
  }

  exporter(format: FormatExport): void {
    this.enCours.set(format);
    this.message.set(null);
    this.api.exporter(format, this.filtres(), this.filiale()).subscribe({
      next: (nom) => {
        this.message.set(`Rapport « ${nom} » téléchargé.`);
        this.enCours.set(null);
      },
      error: () => {
        this.message.set('Le rapport n\'a pas pu être généré (période personnalisée : 90 jours au plus, fin après le début).');
        this.enCours.set(null);
      },
    });
  }

  telecharger(r: RapportHebdomadaire, format: FormatExport): void {
    this.api.telechargerHebdomadaire(r.id, format, this.filiale()).subscribe({
      next: (nom) => this.message.set(`Rapport « ${nom} » téléchargé.`),
      error: () => this.message.set('Ce rapport n\'est plus disponible.'),
    });
  }

  private chargerHistorique(): void {
    this.api.hebdomadaires(this.filiale()).subscribe({
      next: (liste) => this.hebdomadaires.set(liste),
      error: () => this.hebdomadaires.set([]),
    });
  }
}
