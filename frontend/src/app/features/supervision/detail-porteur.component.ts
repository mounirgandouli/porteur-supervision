import { Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { EMPTY, catchError } from 'rxjs';
import {
  COULEURS_SEVERITE,
  DUREES_DEMO_ENVOIS,
  COULEURS_STATUT_AFFICHE,
  LIBELLES_SEVERITE,
  LIBELLES_STATUT,
  LIBELLES_STATUT_AFFICHE,
  LIBELLES_TYPE,
  Mesure,
  PanneSimulee,
  SeveritePanne,
  Porteur,
  accorder,
  formaterDureeDemo,
  libelleContenu,
  statutAffiche,
} from '../../core/modeles';
import { AuthService } from '../../core/auth/auth.service';
import { AlertesService } from '../../core/api/alertes.service';
import { SupervisionService } from '../../core/api/supervision.service';
import { SparklineComponent } from '../../shared/sparkline.component';
import { CommandesPorteurComponent } from '../commandes/commandes-porteur.component';
import { InterventionsPorteurComponent } from '../interventions/interventions-porteur.component';
import { PredictionPorteurComponent } from '../ia/prediction-porteur.component';

/** Panneau de détail d'un Porteur : état courant et courbes des dernières mesures. */
@Component({
  selector: 'app-detail-porteur',
  standalone: true,
  imports: [DatePipe, DecimalPipe, SparklineComponent, CommandesPorteurComponent, InterventionsPorteurComponent,
    PredictionPorteurComponent],
  template: `
    <header class="entete">
      <div>
        <h2>{{ porteur().code }}</h2>
        <p class="discret">{{ porteur().ville }} · {{ libelleType() }}</p>
      </div>
      <button type="button" class="fermer" (click)="fermer.emit()" aria-label="Fermer le détail">×</button>
    </header>

    <span class="badge" [style.--c]="couleur()">{{ libelleStatut() }}</span>
    @if (porteur().modeEconomie) {
      <span class="badge economie" title="Écran à 40 % de luminosité, consommation réduite">Mode économie</span>
    }
    @if (porteur().statutParc === 'EN_MAINTENANCE') {
      <p class="discret">État technique : {{ libelleTechnique() }}</p>
    }

    <!-- Raisons : les alertes actives du Porteur, en temps réel (ce sont elles qui font le statut DEGRADE). -->
    @if (alertesDuPorteur().length > 0) {
      <ul class="raisons">
        @for (a of alertesDuPorteur(); track a.id) {
          <li>
            <span class="severite" [style.--c]="couleursSeverite[a.severite]">{{ libellesSeverite[a.severite] }}</span>
            <span>{{ a.message }}</span>
            <span class="discret">depuis {{ a.ouverteAt | date: 'HH:mm' }}{{ a.statut === 'ACQUITTEE' ? ' · acquittée' : '' }}</span>
          </li>
        }
      </ul>
    } @else if (porteur().statut === 'HORS_LIGNE' && porteur().raisons.length > 0) {
      <!-- hors ligne sans alerte (ex. en maintenance) : la raison vient de la Télémétrie -->
      <ul class="raisons">
        @for (r of porteur().raisons; track r) {
          <li><span>{{ r }}</span></li>
        }
      </ul>
    }

    <dl class="valeurs">
      <div><dt>Batterie</dt><dd>{{ porteur().batteriePct | number: '1.0-0' }} %</dd></div>
      <div><dt>Production</dt><dd>{{ porteur().productionW | number: '1.0-0' }} W</dd></div>
      <div><dt>Consommation</dt><dd>{{ porteur().consommationW | number: '1.0-0' }} W</dd></div>
      <div><dt>Wi-Fi</dt><dd>{{ porteur().utilisateursWifi }} {{ accorder(porteur().utilisateursWifi, 'connecté') }}</dd></div>
      <div><dt>Débit</dt><dd>{{ porteur().debitMbps | number: '1.0-1' }} Mbps</dd></div>
      <div><dt>Écran</dt><dd>{{ porteur().ecranActif ? 'allumé' : (porteur().type === 'D' ? 'sans écran' : 'éteint') }}</dd></div>
      @if (porteur().type !== 'D') {
        <div><dt>Contenu affiché</dt><dd>{{ libelleContenu(porteur().contenuEcran) }}</dd></div>
      }
      <div><dt>Température</dt><dd>{{ porteur().temperatureC | number: '1.0-1' }} °C</dd></div>
      <div><dt>Dernier signal</dt><dd>{{ porteur().derniereMesureAt | date: 'HH:mm:ss' }}</dd></div>
    </dl>

    @if (auth.permissions().lirePredictions) {
      <app-prediction-porteur [code]="porteur().code" />
    }

    <h3>Dernières mesures</h3>
    <figure>
      <figcaption>Batterie (%)</figcaption>
      <app-sparkline [valeurs]="batterie()" [min]="0" [max]="100" couleur="#60a5fa" libelle="Batterie" />
    </figure>
    <figure>
      <figcaption>Production totale (W)</figcaption>
      <app-sparkline [valeurs]="production()" couleur="#34d399" libelle="Production" />
    </figure>
    <figure>
      <figcaption>Consommation (W)</figcaption>
      <app-sparkline [valeurs]="consommation()" couleur="#fb923c" libelle="Consommation" />
    </figure>
    <figure>
      <figcaption>Utilisateurs Wi-Fi</figcaption>
      <app-sparkline [valeurs]="utilisateurs()" couleur="#a78bfa" libelle="Utilisateurs Wi-Fi" />
    </figure>

    <app-commandes-porteur [porteur]="porteur()" />

    <app-interventions-porteur [porteur]="porteur()" />

    @if (auth.permissions().forcerPannes) {
    <section class="demo" aria-labelledby="titre-demo">
      <h3 id="titre-demo">Démo</h3>
      <p class="discret">Pannes simulées cumulables. Les mesures sont modifiées pendant la durée choisie, puis restaurées automatiquement.</p>
      <div class="options-demo">
        <label>Sévérité <select [value]="severiteDemo()" (change)="severiteDemo.set($any($event.target).value)">
          <option value="LEGERE">Légère</option><option value="MOYENNE">Moyenne</option><option value="CRITIQUE">Critique</option>
        </select></label>
        <label>Durée <select [value]="dureeDemo()" (change)="dureeDemo.set(+$any($event.target).value)">
          @for (n of dureesDemo; track n) { <option [value]="n">{{ libelleDuree(n) }}</option> }
        </select></label>
      </div>
      @if (porteur().pannesSimulees?.length) {
        <p class="pannes-actives">Pannes simulées actives : {{ porteur().pannesSimulees!.join(', ') }}</p>
      }
      <div class="boutons-demo">
        @for (b of boutonsDemo; track b.panne) {
          <button type="button" [class.reparer]="b.panne === 'AUCUNE'" (click)="forcerPanne(b.panne)"
                  [disabled]="demoEnCours() || sansEcran(b.panne)" [title]="sansEcran(b.panne) ? infobulleSansEcran : ''">
            {{ b.libelle }}
          </button>
        }
      </div>
      @if (retourDemo(); as r) {
        <p class="retour-demo" [class.erreur]="r.erreur" role="status">{{ r.texte }}</p>
      }
    </section>
    }
  `,
  styles: [`
    :host { display: block; }
    .entete { display: flex; justify-content: space-between; align-items: flex-start; gap: 12px; }
    h2 { margin: 0; font-size: 20px; }
    h3 { margin: 20px 0 8px; font-size: 14px; text-transform: uppercase; letter-spacing: .04em; color: var(--texte-discret); }
    .discret { margin: 2px 0 0; color: var(--texte-discret); font-size: 13px; }
    .fermer { border: 0; background: none; font-size: 24px; line-height: 1; cursor: pointer; color: var(--texte-discret); }
    .badge { display: inline-block; margin-top: 12px; padding: 3px 10px; border-radius: 999px; font-size: 12px; font-weight: 600;
             color: var(--c); background: color-mix(in srgb, var(--c) 15%, transparent); border: 1px solid color-mix(in srgb, var(--c) 35%, transparent); }
    .badge.economie { --c: #2dd4bf; margin-left: 6px; }
    .raisons { margin: 10px 0 0; padding: 0; list-style: none; font-size: 13px; display: flex; flex-direction: column; gap: 6px; }
    .raisons li { display: flex; flex-wrap: wrap; align-items: baseline; gap: 4px 8px; }
    .severite { padding: 1px 7px; border-radius: 999px; font-size: 11px; font-weight: 600;
                color: var(--c); background: color-mix(in srgb, var(--c) 15%, transparent); border: 1px solid color-mix(in srgb, var(--c) 35%, transparent); }
    .raisons .discret { margin: 0; font-size: 12px; }
    .valeurs { display: grid; grid-template-columns: 1fr 1fr; gap: 10px 16px; margin: 16px 0 0; }
    .valeurs div { border-top: 1px solid var(--bordure); padding-top: 6px; }
    dt { font-size: 12px; color: var(--texte-discret); }
    dd { margin: 2px 0 0; font-weight: 600; font-variant-numeric: tabular-nums; }
    figure { margin: 0 0 12px; }
    figcaption { font-size: 12px; color: var(--texte-discret); margin-bottom: 2px; }
    .demo { margin-top: 8px; padding-top: 4px; border-top: 1px dashed var(--bordure); }
    .boutons-demo { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 8px; }
    .options-demo { display: flex; flex-wrap: wrap; gap: 12px; margin-top: 8px; }
    .options-demo label { display: flex; align-items: center; gap: 6px; color: var(--texte-discret); font-size: 12px; }
    .options-demo select { font: inherit; color: var(--texte); background: var(--surface); border: 1px solid var(--bordure); border-radius: 5px; padding: 4px; }
    .pannes-actives { color: var(--alerte); font-size: 12px; font-weight: 600; }
    .boutons-demo button { font: inherit; font-size: 12px; font-weight: 500; padding: 5px 10px; border-radius: 6px;
                           border: 1px solid color-mix(in srgb, var(--alerte) 45%, var(--bordure));
                           background: var(--surface); color: var(--alerte); cursor: pointer; }
    .boutons-demo button.reparer { border-color: color-mix(in srgb, var(--ok) 45%, var(--bordure)); color: var(--ok); }
    .boutons-demo button:hover:not(:disabled) { background: var(--survol); }
    .boutons-demo button:disabled { opacity: 0.45; cursor: default; }
    .retour-demo { margin: 8px 0 0; font-size: 12px; color: var(--ok); }
    .retour-demo.erreur { color: var(--panne); }
  `],
})
export class DetailPorteurComponent {
  readonly porteur = input.required<Porteur>();
  readonly mesures = input.required<Mesure[]>();
  readonly fermer = output<void>();

  private readonly alertes = inject(AlertesService);
  private readonly supervision = inject(SupervisionService);
  readonly auth = inject(AuthService);

  readonly boutonsDemo: { panne: PanneSimulee; libelle: string }[] = [
    { panne: 'BATTERIE', libelle: 'Panne batterie' },
    { panne: 'ECRAN', libelle: 'Panne écran' },
    { panne: 'RESEAU', libelle: 'Panne réseau' },
    { panne: 'CAPTEURS_METEO', libelle: 'Panne capteurs météo' },
    { panne: 'AUCUNE', libelle: 'Réparer' },
    { panne: 'ECHEC_COMMANDE', libelle: 'Échec de la prochaine commande' },
    { panne: 'DEGRADATION_BATTERIE', libelle: 'Dégradation lente de la batterie' },
  ];
  readonly demoEnCours = signal(false);
  readonly retourDemo = signal<{ texte: string; erreur: boolean } | null>(null);
  readonly severiteDemo = signal<SeveritePanne>('CRITIQUE');
  readonly dureeDemo = signal(20);
  /** Période réelle d'un envoi du simulateur, lue de la configuration (5 s par défaut). */
  readonly periodeEnvoiS = signal(5);
  readonly dureesDemo = DUREES_DEMO_ENVOIS;
  readonly couleursSeverite = COULEURS_SEVERITE;
  readonly libellesSeverite = LIBELLES_SEVERITE;
  /** Déjà triées par le service : les plus graves puis les plus récentes. */
  readonly alertesDuPorteur = computed(() => this.alertes.actives().filter((a) => a.porteurCode === this.porteur().code));

  readonly accorder = accorder;
  readonly libelleContenu = libelleContenu;
  readonly libelleStatut = computed(() => LIBELLES_STATUT_AFFICHE[statutAffiche(this.porteur())]);
  /** Pendant une maintenance, l'état technique reste consultable sous le badge. */
  readonly libelleTechnique = computed(() => LIBELLES_STATUT[this.porteur().statut]);
  readonly libelleType = computed(() => LIBELLES_TYPE[this.porteur().type]);
  readonly couleur = computed(() => COULEURS_STATUT_AFFICHE[statutAffiche(this.porteur())]);

  readonly batterie = computed(() => this.mesures().map((m) => m.batteriePct));
  readonly production = computed(() => this.mesures().map((m) => m.productionSolaireW + m.productionEolienneW));
  readonly consommation = computed(() => this.mesures().map((m) => m.consommationW));
  readonly utilisateurs = computed(() => this.mesures().map((m) => m.utilisateursWifi));

  libelleDuree(envois: number): string {
    return formaterDureeDemo(envois, this.periodeEnvoiS());
  }

  constructor() {
    if (this.auth.permissions().forcerPannes) {
      this.supervision.configurationDemo().pipe(catchError(() => EMPTY), takeUntilDestroyed())
        .subscribe((c) => this.periodeEnvoiS.set(c.periodeEnvoiSecondes));
    }
    // Le message de la démo concerne le Porteur affiché : on l'efface quand on en change.
    effect(() => {
      this.porteur().code;
      untracked(() => this.retourDemo.set(null));
    });
  }

  readonly infobulleSansEcran = "Type D : pas d'écran";

  /** Une panne d'écran n'a pas de sens pour un Porteur de type D. */
  sansEcran(panne: PanneSimulee): boolean {
    return panne === 'ECRAN' && this.porteur().type === 'D';
  }

  forcerPanne(panne: PanneSimulee): void {
    const code = this.porteur().code;
    this.demoEnCours.set(true);
    this.retourDemo.set(null);
    this.supervision.forcerPanne(code, panne, this.dureeDemo(), this.severiteDemo()).subscribe({
      next: () => {
        this.demoEnCours.set(false);
        this.retourDemo.set({
          texte: panne === 'AUCUNE'
            ? `Restauration complète envoyée à ${code}.`
            : panne === 'ECHEC_COMMANDE'
              ? `La prochaine commande envoyée à ${code} échouera.`
              : panne === 'DEGRADATION_BATTERIE'
                ? `Dégradation lente de la batterie de ${code} : la charge va baisser progressivement ; l’IA doit `
                  + 'lever une alerte préventive avant l’alerte « Batterie faible ».'
              : `${this.boutonsDemo.find((b) => b.panne === panne)!.libelle} (${this.severiteDemo().toLowerCase()}) envoyée à ${code} pour ${this.libelleDuree(this.dureeDemo())}.`,
          erreur: false,
        });
      },
      error: (e) => {
        this.demoEnCours.set(false);
        this.retourDemo.set({ texte: e?.error?.detail ?? 'Commande impossible (service Télémétrie injoignable ?).', erreur: true });
      },
    });
  }
}
