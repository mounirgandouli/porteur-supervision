import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, of, timer } from 'rxjs';
import { AuthService } from '../../core/auth/auth.service';
import { IaService } from '../../core/api/ia.service';
import { StockService } from '../../core/api/stock.service';
import { MouvementStock, PieceStock, PredictionPorteur } from '../../core/modeles';

/** Mêmes seuils que l'alerte préventive (IA_SEUIL_AUTONOMIE_H et IA_SEUIL_RISQUE, valeurs par défaut). */
export const SEUIL_AUTONOMIE_H = 3;
export const SEUIL_RISQUE = 70;
const REFERENCE_BATTERIE = 'BATTERIE';
const RAFRAICHISSEMENT_MS = 10000;

/**
 * Besoin prévisionnel en batteries : Porteurs dont la prédiction IA actuelle déclenche une alerte préventive batterie
 * (autonomie prévue sous 3 h ou risque de panne au-dessus de 70) comparés au stock. Estimation indicative : une batterie
 * par Porteur concerné, sans tenir compte des délais de livraison.
 */
export function besoinBatteries(predictions: PredictionPorteur[], stockBatteries: number): { porteurs: number; acommander: number } {
  const porteurs = predictions.filter((p) => p.fraicheur !== 'PERIMEE'
    && (p.metriqueAlerte === null || p.metriqueAlerte === 'BATTERIE_PCT')
    && (p.autonomieH < SEUIL_AUTONOMIE_H || p.risque > SEUIL_RISQUE)).length;
  return { porteurs, acommander: Math.max(0, porteurs - stockBatteries) };
}

/** Stock des pièces de rechange : quantités, badge « Stock bas », réapprovisionnement et besoin prévisionnel. */
@Component({
  selector: 'app-stock',
  standalone: true,
  imports: [DatePipe],
  template: `
    <header class="barre"><h1>Stock des pièces</h1></header>
    @if (erreur()) { <p role="alert" class="erreur">{{ erreur() }}</p> }
    @if (succes()) { <p role="status" class="succes">{{ succes() }}</p> }

    @if (besoin(); as b) {
      <section class="bloc besoin" aria-label="Besoin prévisionnel">
        <h2>Besoin prévisionnel</h2>
        <p class="gros">
          @if (b.acommander > 0) {
            <strong class="alerte">Commander {{ b.acommander }} batterie{{ b.acommander > 1 ? 's' : '' }}</strong>
          } @else {
            <strong>Stock de batteries suffisant</strong>
          }
        </p>
        <p>{{ b.porteurs }} Porteur{{ b.porteurs > 1 ? 's' : '' }} en alerte préventive batterie, pour {{ stockBatteries() }}
          batterie{{ stockBatteries() > 1 ? 's' : '' }} en stock.</p>
        <p class="petit">Estimation indicative fondée sur les alertes préventives.</p>
      </section>
    }

    <section class="bloc" aria-label="Pièces">
      <h2>Pièces ({{ pieces().length }})</h2>
      <table>
        <thead><tr><th>Pièce</th><th>Référence</th><th>Quantité</th><th>Seuil minimal</th><th>État</th>@if (peutReapprovisionner()) { <th></th> }</tr></thead>
        <tbody>
          @for (p of pieces(); track p.reference) {
            <tr>
              <td>{{ p.libelle }}</td>
              <td class="mono">{{ p.reference }}</td>
              <td class="nombre"><strong>{{ p.quantite }}</strong></td>
              <td class="nombre">{{ p.seuilMinimal }}</td>
              <td>
                @if (p.stockBas) { <span class="badge bas" data-stock-bas>Stock bas</span> } @else { <span class="badge ok">Suffisant</span> }
              </td>
              @if (peutReapprovisionner()) {
                <td>
                  @if (ouvert() === p.reference) {
                    <input type="number" min="1" max="10000" class="quantite" [value]="ajout()" (input)="ajout.set($any($event.target).valueAsNumber)"
                           aria-label="Quantité à ajouter" />
                    <button type="button" class="bouton principal" (click)="valider(p)" [disabled]="enCours() || !(ajout() >= 1)">Valider</button>
                    <button type="button" class="bouton" (click)="ouvert.set(null)">Annuler</button>
                  } @else {
                    <button type="button" class="bouton" (click)="ouvrir(p)">Réapprovisionner</button>
                  }
                </td>
              }
            </tr>
          } @empty {
            <tr><td colspan="6" class="petit">{{ charge() ? 'Aucune pièce.' : 'Chargement…' }}</td></tr>
          }
        </tbody>
      </table>
    </section>

    <section class="bloc" aria-label="Mouvements">
      <h2>Derniers mouvements</h2>
      @if (mouvements().length === 0) {
        <p class="petit">Aucun mouvement.</p>
      } @else {
        <table>
          <thead><tr><th>Date</th><th>Pièce</th><th>Quantité</th><th>Intervention</th><th>Auteur</th></tr></thead>
          <tbody>
            @for (m of mouvements(); track m.id) {
              <tr>
                <td>{{ m.date | date: 'dd/MM/yyyy HH:mm:ss' }}</td>
                <td class="mono">{{ m.pieceReference }}</td>
                <td class="nombre" [class.sortie]="m.quantite < 0">{{ m.quantite > 0 ? '+' : '' }}{{ m.quantite }}</td>
                <td>{{ m.interventionId ? '#' + m.interventionId : 'Réapprovisionnement' }}</td>
                <td>{{ m.auteur }}</td>
              </tr>
            }
          </tbody>
        </table>
      }
    </section>
  `,
  styles: [`
    .bloc { margin: 16px 0; padding: 12px 16px; background: var(--surface); border: 1px solid var(--bordure); border-radius: 10px; }
    h2 { margin: 0 0 8px; font-size: 15px; }
    table { width: 100%; text-align: left; border-collapse: collapse; }
    th { background: var(--entete-tableau); font-size: 12px; color: var(--texte-discret); }
    th, td { padding: 8px 10px; border-bottom: 1px solid var(--bordure); }
    .nombre { text-align: right; font-variant-numeric: tabular-nums; }
    .mono { font-family: var(--police-mono, monospace); font-size: 12px; }
    .petit { font-size: 12px; color: var(--texte-discret); margin: 4px 0 0; }
    .gros { font-size: 18px; margin: 4px 0; }
    .alerte { color: #e5604d; }
    .badge { display: inline-block; font-size: 12px; font-weight: 600; padding: 2px 10px; border-radius: 999px; border: 1px solid var(--bordure); }
    .badge.bas { color: #fff; background: #c0392b; border-color: #c0392b; }
    .badge.ok { color: var(--texte-discret); }
    .quantite { width: 80px; margin-right: 6px; }
    .sortie { color: #e5604d; }
    .erreur { color: #e5604d; }
    .succes { color: #4caf7d; }
  `],
})
export class StockComponent {
  private readonly stock = inject(StockService);
  private readonly ia = inject(IaService);
  readonly auth = inject(AuthService);

  readonly pieces = signal<PieceStock[]>([]);
  readonly mouvements = signal<MouvementStock[]>([]);
  readonly predictions = signal<PredictionPorteur[] | null>(null);
  readonly charge = signal(false);
  readonly ouvert = signal<string | null>(null);
  readonly ajout = signal(1);
  readonly enCours = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);

  readonly peutReapprovisionner = computed(() => this.auth.permissions().gererStock);
  readonly stockBatteries = computed(() => this.pieces().find((p) => p.reference === REFERENCE_BATTERIE)?.quantite ?? 0);
  /** Absent (carte masquée) quand les prédictions ne sont pas lisibles par ce rôle ou que le service IA est injoignable. */
  readonly besoin = computed(() => {
    const predictions = this.predictions();
    return predictions === null ? null : besoinBatteries(predictions, this.stockBatteries());
  });

  constructor() {
    this.charger();
    timer(RAFRAICHISSEMENT_MS, RAFRAICHISSEMENT_MS).pipe(takeUntilDestroyed()).subscribe(() => this.charger());
  }

  charger(): void {
    this.stock.pieces().subscribe({
      next: (liste) => { this.pieces.set(liste); this.charge.set(true); },
      error: () => { this.erreur.set('Service Interventions injoignable.'); this.charge.set(true); },
    });
    this.stock.mouvements().subscribe({ next: (m) => this.mouvements.set(m), error: () => undefined });
    this.ia.risques(200).pipe(catchError(() => of(null))).subscribe((liste) => this.predictions.set(liste));
  }

  ouvrir(p: PieceStock): void {
    this.ouvert.set(p.reference);
    this.ajout.set(1);
    this.erreur.set(null);
    this.succes.set(null);
  }

  valider(p: PieceStock): void {
    if (!(this.ajout() >= 1)) { return; }
    this.enCours.set(true);
    this.erreur.set(null);
    this.stock.reapprovisionner(p.reference, this.ajout()).subscribe({
      next: (maj) => {
        this.succes.set(`Stock de « ${maj.libelle} » : ${maj.quantite} en stock.`);
        this.ouvert.set(null);
        this.enCours.set(false);
        this.charger();
      },
      error: (e: HttpErrorResponse) => {
        this.erreur.set(e.status === 400 || e.status === 409 ? (e.error?.detail ?? 'Réapprovisionnement refusé.') : 'Réapprovisionnement impossible.');
        this.enCours.set(false);
      },
    });
  }
}
