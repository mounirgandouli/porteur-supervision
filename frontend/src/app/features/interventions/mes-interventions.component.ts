import { Component, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import {
  COULEURS_PRIORITE,
  COULEURS_STATUT_INTERVENTION,
  DomaineControle,
  Intervention,
  PieceRemplacee,
  LIBELLES_DOMAINE_CONTROLE,
  LIBELLES_RESULTAT_CONTROLE,
  LIBELLES_PRIORITE,
  LIBELLES_STATUT_INTERVENTION,
  PRIORITES,
  ResultatControle,
  RESULTATS_CONTROLE,
} from '../../core/modeles';
import { InterventionsService, messageErreurIntervention } from '../../core/api/interventions.service';
import { PredictionPorteurComponent } from '../ia/prediction-porteur.component';
import { StockService } from '../../core/api/stock.service';
import { PieceStock, PieceUtilisee } from '../../core/modeles';

/** Longueur minimale du rapport (même règle que le service Interventions). */
export const RAPPORT_MIN = 10;

/**
 * Page d'accueil du technicien : ses interventions à faire (Démarrer, puis Terminer avec un rapport obligatoire)
 * et les dernières terminées. Le serveur ne renvoie que les interventions qui lui sont assignées.
 */
@Component({
  selector: 'app-mes-interventions',
  standalone: true,
  imports: [DatePipe, PredictionPorteurComponent],
  styleUrl: './interventions.component.css',
  template: `
    <header class="barre">
      <div>
        <h1>Mes interventions</h1>
        <p class="sous-titre">Démarrez une intervention en arrivant sur site, terminez-la avec votre rapport.</p>
      </div>
      <button type="button" class="bouton" (click)="charger()">Actualiser</button>
    </header>

    @if (erreur(); as e) {
      <div class="bandeau erreur" role="alert">{{ e }}</div>
    }
    @if (succes(); as s) {
      <div class="bandeau succes" role="status">{{ s }}</div>
    }

    <h2 class="section">À faire ({{ aFaire().length }})</h2>
    <div class="cartes">
      @for (i of aFaire(); track i.id) {
        <article class="carte" [style.--c]="couleursPriorite[i.priorite]">
          <div class="carte-entete">
            <h3>{{ i.porteurCode }} · {{ i.titre }}</h3>
            <span>
              <span class="pastille" [style.--c]="couleursPriorite[i.priorite]">{{ libellesPriorite[i.priorite] }}</span>
              <span class="pastille" [style.--c]="couleursStatut[i.statut]">{{ libellesStatut[i.statut] }}</span>
            </span>
          </div>
          <p class="discret">
            Prévue le {{ i.datePrevue | date: 'dd/MM/yyyy' }} · créée par {{ i.createur }}
            @if (i.alerteId) { · alerte #{{ i.alerteId }} }
            @if (i.commandeId) { · commande #{{ i.commandeId }} }
            @if (i.dateDebut) { · démarrée à {{ i.dateDebut | date: 'HH:mm' }} }
          </p>
          @if (i.nature === 'PREVENTIVE') {
            <p><strong>Contrôle préventif :</strong>
              {{ domainesAffiches(i) }}
            </p>
          }
          @if (i.description) {
            <p>{{ i.description }}</p>
          }
          <!-- BF8 : risque et explication de l'IA, pour savoir quoi vérifier sur site -->
          <app-prediction-porteur [code]="i.porteurCode" [compact]="true" />

          @if (i.statut === 'PLANIFIEE') {
            @if (aDemarrer() === i.id) {
              <div class="confirmation" role="alertdialog">
                <span>Démarrer l'intervention sur {{ i.porteurCode }} ?</span>
                <button type="button" class="bouton principal" (click)="demarrer(i)" [disabled]="enCours()">Confirmer</button>
                <button type="button" class="bouton" (click)="aDemarrer.set(null)">Annuler</button>
              </div>
            } @else {
              <div class="actions">
                <button type="button" class="bouton principal" (click)="aDemarrer.set(i.id)">Démarrer</button>
              </div>
            }
          } @else if (rapportOuvert() === i.id) {
            @if (i.nature === 'PREVENTIVE') {
              <fieldset>
                <legend>Résultat de chaque contrôle</legend>
                @for (d of i.domainesControle ?? []; track d) {
                  <label>{{ libellesDomaineControle[d] }}
                    <select [value]="resultatsControle()[d] ?? ''"
                            (change)="choisirResultat(d, $any($event.target).value)">
                      <option value="">Choisir un résultat</option>
                      @for (r of resultatsDisponibles; track r) {
                        <option [value]="r">{{ libellesResultatControle[r] }}</option>
                      }
                    </select>
                    @if (resultatsControle()[d] === 'REPARATION_NECESSAIRE') {
                      <label><input type="checkbox" [checked]="remplacements()[d] === true"
                                    (change)="basculerRemplacement(d, $any($event.target).checked)" /> Pièce remplacée pendant cette intervention</label>
                      @if (remplacements()[d]) {
                        <input [value]="pieces()[d]?.reference ?? ''" placeholder="Référence de la pièce neuve"
                               (input)="modifierPiece(d, 'reference', $any($event.target).value)" />
                        <input [value]="pieces()[d]?.numeroSerie ?? ''" placeholder="Numéro de série neuf"
                               (input)="modifierPiece(d, 'numeroSerie', $any($event.target).value)" />
                      }
                    }
                  </label>
                }
              </fieldset>
            }
            <fieldset class="pieces-utilisees" aria-label="Pièces de rechange utilisées">
              <legend>Pièces de rechange utilisées (facultatif)</legend>
              @for (u of piecesUtilisees(); track $index) {
                <div class="ligne-piece">
                  <select [value]="u.reference" (change)="modifierPieceUtilisee($index, 'reference', $any($event.target).value)" aria-label="Pièce">
                    @for (p of piecesStock(); track p.reference) {
                      <option [value]="p.reference" [selected]="p.reference === u.reference">{{ p.libelle }} ({{ p.quantite }} en stock)</option>
                    }
                  </select>
                  <input type="number" min="1" [max]="disponible(u.reference)" [value]="u.quantite" aria-label="Quantité"
                         (input)="modifierPieceUtilisee($index, 'quantite', $any($event.target).valueAsNumber)" />
                  <button type="button" class="bouton" (click)="retirerPieceUtilisee($index)">Retirer</button>
                </div>
              }
              <button type="button" class="bouton" (click)="ajouterPieceUtilisee()"
                      [disabled]="piecesUtilisees().length >= piecesStock().length">Ajouter une pièce</button>
            </fieldset>
            <label>Rapport d'intervention (obligatoire)
              <textarea rows="4" [value]="rapport()" (input)="rapport.set($any($event.target).value)"
                        placeholder="Ce qui a été constaté et fait sur site"></textarea>
              @if (rapportTropCourt()) {
                <span class="discret">{{ rapportMin }} caractères au moins.</span>
              }
            </label>
            <div class="actions">
              <button type="button" class="bouton principal" (click)="terminer(i)" [disabled]="enCours() || rapportTropCourt() || !resultatsComplets(i) || !remplacementsComplets(i)">
                Valider la fin
              </button>
              <button type="button" class="bouton" (click)="rapportOuvert.set(null)">Annuler</button>
            </div>
          } @else {
            <div class="actions">
              <button type="button" class="bouton principal" (click)="ouvrirRapport(i)">Terminer</button>
            </div>
          }
        </article>
      } @empty {
        <p class="vide">{{ charge() ? 'Aucune intervention à faire.' : 'Chargement…' }}</p>
      }
    </div>

    @if (historique().length > 0) {
      <h2 class="section">Dernières terminées ou annulées</h2>
      <div class="cartes">
        @for (i of historique(); track i.id) {
          <article class="carte" [style.--c]="couleursStatut[i.statut]">
            <div class="carte-entete">
              <h3>{{ i.porteurCode }} · {{ i.titre }}</h3>
              <span class="pastille" [style.--c]="couleursStatut[i.statut]">{{ libellesStatut[i.statut] }}</span>
            </div>
            <p class="discret">{{ i.dateFin | date: 'dd/MM HH:mm' }}{{ i.rapport ? ' · ' + i.rapport : '' }}{{ i.motifAnnulation ? ' · ' + i.motifAnnulation : '' }}</p>
            @if (i.nature === 'PREVENTIVE' && i.resultatsControle) {
              <p class="discret">Résultats : {{ resultatsAffiches(i) }}</p>
            }
            @for (d of i.domainesControle ?? []; track d) {
              @if (i.piecesRemplacees?.[d]; as piece) { <p class="discret">Pièce remplacée — {{ libellesDomaineControle[d] }} : réf. {{ piece.reference }}, série {{ piece.numeroSerie }}</p> }
            }
          </article>
        }
      </div>
    }
  `,
})
export class MesInterventionsComponent {
  private readonly api = inject(InterventionsService);
  private readonly stock = inject(StockService);

  readonly interventions = signal<Intervention[]>([]);
  readonly charge = signal(false);
  readonly aDemarrer = signal<number | null>(null);
  readonly rapportOuvert = signal<number | null>(null);
  readonly rapport = signal('');
  readonly resultatsControle = signal<Partial<Record<DomaineControle, ResultatControle>>>({});
  readonly pieces = signal<Partial<Record<DomaineControle, PieceRemplacee>>>({});
  readonly remplacements = signal<Partial<Record<DomaineControle, boolean>>>({});
  readonly enCours = signal(false);
  /** Pièces de rechange du stock, et celles que le technicien déclare avoir utilisées (référence + quantité). */
  readonly piecesStock = signal<PieceStock[]>([]);
  readonly piecesUtilisees = signal<PieceUtilisee[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);

  readonly rapportMin = RAPPORT_MIN;
  readonly libellesPriorite = LIBELLES_PRIORITE;
  readonly couleursPriorite = COULEURS_PRIORITE;
  readonly libellesStatut = LIBELLES_STATUT_INTERVENTION;
  readonly couleursStatut = COULEURS_STATUT_INTERVENTION;
  readonly libellesDomaineControle = LIBELLES_DOMAINE_CONTROLE;
  readonly resultatsDisponibles = RESULTATS_CONTROLE;
  readonly libellesResultatControle = LIBELLES_RESULTAT_CONTROLE;

  /** En cours d'abord, puis par priorité et date prévue. */
  readonly aFaire = computed(() => this.interventions()
    .filter((i) => i.statut === 'PLANIFIEE' || i.statut === 'EN_COURS')
    .sort((a, b) => (a.statut === 'EN_COURS' ? 0 : 1) - (b.statut === 'EN_COURS' ? 0 : 1)
      || PRIORITES.indexOf(a.priorite) - PRIORITES.indexOf(b.priorite)
      || a.datePrevue.localeCompare(b.datePrevue)));
  readonly historique = computed(() => this.interventions()
    .filter((i) => i.statut === 'TERMINEE' || i.statut === 'ANNULEE').slice(0, 10));
  readonly rapportTropCourt = computed(() => this.rapport().trim().length < RAPPORT_MIN);

  constructor() {
    this.charger();
  }

  charger(): void {
    this.api.lister().subscribe({
      next: (liste) => {
        this.interventions.set(liste);
        this.charge.set(true);
      },
      error: (e) => {
        this.erreur.set(messageErreurIntervention(e));
        this.charge.set(true);
      },
    });
  }

  ouvrirRapport(i: Intervention): void {
    this.rapport.set('');
    this.resultatsControle.set({});
    this.pieces.set({});
    this.remplacements.set({});
    this.piecesUtilisees.set([]);
    this.stock.pieces().subscribe({ next: (p) => this.piecesStock.set(p), error: () => this.piecesStock.set([]) });
    this.erreur.set(null);
    this.rapportOuvert.set(i.id);
  }

  demarrer(i: Intervention): void {
    this.agir(this.api.demarrer(i.id), `Intervention #${i.id} démarrée.`);
  }

  terminer(i: Intervention): void {
    if (this.rapportTropCourt() || !this.resultatsComplets(i) || !this.remplacementsComplets(i)) {
      return;
    }
    const resultats = i.nature === 'PREVENTIVE' ? this.resultatsControle() as Record<DomaineControle, ResultatControle> : {};
    const pieces = Object.fromEntries(Object.entries(this.pieces()).filter(([d]) => this.remplacements()[d as DomaineControle])) as Partial<Record<DomaineControle, PieceRemplacee>>;
    const utilisees = this.piecesUtilisees().filter((u) => u.reference && u.quantite >= 1);
    this.agir(this.api.terminer(i.id, this.rapport().trim(), resultats, pieces, utilisees), `Intervention #${i.id} terminée : merci pour le rapport.`);
  }

  ajouterPieceUtilisee(): void {
    const premiere = this.piecesStock().find((p) => !this.piecesUtilisees().some((u) => u.reference === p.reference));
    if (premiere) {
      this.piecesUtilisees.set([...this.piecesUtilisees(), { reference: premiere.reference, quantite: 1 }]);
    }
  }

  modifierPieceUtilisee(index: number, champ: 'reference' | 'quantite', valeur: string | number): void {
    this.piecesUtilisees.set(this.piecesUtilisees().map((u, i) => (i === index
      ? { ...u, [champ]: champ === 'quantite' ? Math.max(1, Math.floor(Number(valeur)) || 1) : String(valeur) } : u)));
  }

  retirerPieceUtilisee(index: number): void {
    this.piecesUtilisees.set(this.piecesUtilisees().filter((_, i) => i !== index));
  }

  disponible(reference: string): number {
    return this.piecesStock().find((p) => p.reference === reference)?.quantite ?? 0;
  }

  basculerRemplacement(d: DomaineControle, actif: boolean): void {
    this.remplacements.set({ ...this.remplacements(), [d]: actif });
  }

  modifierPiece(d: DomaineControle, champ: keyof PieceRemplacee, valeur: string): void {
    this.pieces.set({ ...this.pieces(), [d]: { reference: '', numeroSerie: '', ...this.pieces()[d], [champ]: valeur } });
  }

  remplacementsComplets(i: Intervention): boolean {
    return (i.domainesControle ?? []).every((d) => !this.remplacements()[d]
      || (!!this.pieces()[d]?.reference.trim() && !!this.pieces()[d]?.numeroSerie.trim()));
  }

  choisirResultat(domaine: DomaineControle, resultat: ResultatControle | ''): void {
    const resultats = { ...this.resultatsControle() };
    if (resultat) resultats[domaine] = resultat;
    else delete resultats[domaine];
    this.resultatsControle.set(resultats);
  }

  resultatsComplets(i: Intervention): boolean {
    if (i.nature !== 'PREVENTIVE') return true;
    return (i.domainesControle ?? []).length > 0
      && (i.domainesControle ?? []).every((d) => !!this.resultatsControle()[d]);
  }

  domainesAffiches(i: Intervention): string {
    return (i.domainesControle ?? []).map((d) => this.libellesDomaineControle[d]).join(', ');
  }

  resultatsAffiches(i: Intervention): string {
    return (i.domainesControle ?? []).map((d) =>
      `${this.libellesDomaineControle[d]} : ${i.resultatsControle?.[d] ? this.libellesResultatControle[i.resultatsControle[d]!] : '—'}`,
    ).join(' · ');
  }

  private agir(appel: ReturnType<InterventionsService['demarrer']>, message: string): void {
    this.enCours.set(true);
    this.erreur.set(null);
    this.succes.set(null);
    appel.subscribe({
      next: () => {
        this.enCours.set(false);
        this.aDemarrer.set(null);
        this.rapportOuvert.set(null);
        this.succes.set(message);
        this.charger();
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(messageErreurIntervention(e));
      },
    });
  }
}
