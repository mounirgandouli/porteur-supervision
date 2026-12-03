import { Component, inject, signal } from '@angular/core';
import {
  LIBELLES_METRIQUE,
  LIBELLES_SEVERITE,
  METRIQUES_BOOLEENNES,
  RegleAlerte,
  SYMBOLES_OPERATEUR,
  Severite,
} from '../../core/modeles';
import { AuthService } from '../../core/auth/auth.service';
import { AlertesService } from '../../core/api/alertes.service';

/** Ligne éditable : copie de travail de la règle, comparée à l'original pour savoir s'il y a à enregistrer. */
interface Ligne {
  regle: RegleAlerte;
  seuil: number;
  severite: Severite;
  active: boolean;
}

/** Règles d'alerte : seuil, sévérité, activation. Un changement s'applique dès la mesure suivante. */
@Component({
  selector: 'app-regles',
  standalone: true,
  template: `
    <header class="barre">
      <div>
        <h1>Règles d'alerte</h1>
        @if (auth.permissions().modifierRegles) {
          <p class="sous-titre">Un changement s'applique dès la mesure suivante. Désactiver une règle résout ses alertes en cours.</p>
        } @else {
          <p class="sous-titre">Lecture seule : seul un administrateur peut modifier les règles.</p>
        }
      </div>
    </header>

    @if (erreur(); as e) {
      <div class="bandeau erreur" role="alert">{{ e }}</div>
    }
    @if (succes(); as s) {
      <div class="bandeau succes" role="status">{{ s }}</div>
    }

    <section class="panneau">
      <div class="tableau-conteneur">
        <table>
          <thead>
            <tr>
              <th>Règle</th>
              <th>Condition</th>
              <th>Seuil</th>
              <th>Sévérité</th>
              <th>Active</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            @for (l of lignes(); track l.regle.id) {
              <tr [class.inactive]="!l.active">
                <td>
                  <span class="nom">{{ l.regle.nom }}</span>
                  <span class="discret">{{ metriques[l.regle.metrique] }}</span>
                </td>
                <td class="condition">{{ symboles[l.regle.operateur] }}</td>
                <td>
                  @if (estBooleenne(l)) {
                    <span class="discret">{{ l.regle.condition || (symboles[l.regle.operateur] + ' ' + l.regle.seuil) }}</span>
                  } @else {
                    <input type="number" step="any" [value]="l.seuil" [attr.aria-label]="'Seuil de ' + l.regle.nom"
                           [disabled]="!auth.permissions().modifierRegles"
                           (input)="changer(l, { seuil: $any($event.target).valueAsNumber })" />
                  }
                </td>
                <td>
                  <!-- Sélection portée par chaque <option> : un [value] sur le <select> est appliqué avant que
                       les options existent, et le navigateur retombe alors sur la première (« Mineure »). -->
                  <select [attr.aria-label]="'Sévérité de ' + l.regle.nom" [disabled]="!auth.permissions().modifierRegles"
                          (change)="changer(l, { severite: $any($event.target).value })">
                    @for (s of severites; track s) {
                      <option [value]="s" [selected]="s === l.severite">{{ libellesSeverite[s] }}</option>
                    }
                  </select>
                </td>
                <td>
                  <label class="interrupteur">
                    <input type="checkbox" [checked]="l.active" [disabled]="!auth.permissions().modifierRegles"
                           (change)="changer(l, { active: $any($event.target).checked })" />
                    {{ l.active ? 'oui' : 'non' }}
                  </label>
                </td>
                <td class="num">
                  @if (auth.permissions().modifierRegles) {
                  <button type="button" class="bouton principal" [disabled]="!modifiee(l) || !seuilValide(l) || enCours() === l.regle.id"
                          (click)="enregistrer(l)">Enregistrer</button>
                  }
                </td>
              </tr>
            } @empty {
              <tr><td colspan="6" class="vide">{{ charge() ? 'Aucune règle.' : 'Chargement…' }}</td></tr>
            }
          </tbody>
        </table>
      </div>
    </section>
  `,
  styles: [`
    :host { display: block; }
    .barre { margin-bottom: 16px; }
    h1 { margin: 0; font-size: 22px; letter-spacing: -0.01em; }
    .sous-titre { margin: 4px 0 0; color: var(--texte-discret); font-size: 13px; }
    .bandeau { margin-bottom: 12px; padding: 10px 14px; border-radius: 8px; font-size: 14px; }
    .bandeau.erreur { background: color-mix(in srgb, var(--panne) 10%, transparent); color: var(--panne); }
    .bandeau.succes { background: color-mix(in srgb, var(--ok) 10%, transparent); color: var(--ok); }
    .panneau { border: 1px solid var(--bordure); border-radius: 10px; background: var(--surface); padding: 12px; }
    .tableau-conteneur { overflow-x: auto; }
    table { width: 100%; border-collapse: collapse; font-size: 13px; }
    th { text-align: left; font-weight: 500; color: var(--texte-discret); font-size: 12px; padding: 6px 8px;
         border-bottom: 1px solid var(--bordure); }
    td { padding: 8px; border-bottom: 1px solid var(--bordure); vertical-align: middle; }
    tr.inactive .nom { color: var(--texte-discret); }
    .nom { display: block; font-weight: 600; }
    .discret { display: block; color: var(--texte-discret); font-size: 12px; }
    .condition { font-size: 16px; text-align: center; width: 1%; }
    .num { text-align: right; }
    .vide { text-align: center; color: var(--texte-discret); padding: 32px 8px; }
    input[type='number'], select {
      font: inherit; font-size: 14px; color: var(--texte); background: var(--champ);
      border: 1px solid var(--bordure); border-radius: 8px; padding: 6px 8px;
    }
    input[type='number'] { width: 7em; }
    .interrupteur { display: inline-flex; align-items: center; gap: 6px; cursor: pointer; }
    .bouton { font: inherit; font-size: 13px; font-weight: 500; padding: 6px 12px; border-radius: 8px; cursor: pointer;
              border: 1px solid var(--accent); background: var(--accent); color: var(--accent-fonce); font-weight: 600; }
    .bouton:disabled { opacity: 0.35; cursor: default; }
  `],
})
export class ReglesComponent {
  private readonly api = inject(AlertesService);
  readonly auth = inject(AuthService);

  readonly lignes = signal<Ligne[]>([]);
  readonly charge = signal(false);
  readonly enCours = signal<number | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);

  readonly severites: Severite[] = ['MINEURE', 'MAJEURE', 'CRITIQUE'];
  readonly libellesSeverite = LIBELLES_SEVERITE;
  readonly metriques = LIBELLES_METRIQUE;
  readonly symboles = SYMBOLES_OPERATEUR;

  constructor() {
    this.charger();
  }

  estBooleenne(l: Ligne): boolean {
    return METRIQUES_BOOLEENNES.includes(l.regle.metrique);
  }

  changer(l: Ligne, modification: Partial<Omit<Ligne, 'regle'>>): void {
    this.succes.set(null);
    this.lignes.update((liste) => liste.map((x) => (x.regle.id === l.regle.id ? { ...x, ...modification } : x)));
  }

  modifiee(l: Ligne): boolean {
    return l.seuil !== l.regle.seuil || l.severite !== l.regle.severite || l.active !== l.regle.active;
  }

  seuilValide(l: Ligne): boolean {
    return Number.isFinite(l.seuil);
  }

  enregistrer(l: Ligne): void {
    const r = l.regle;
    this.enCours.set(r.id);
    this.erreur.set(null);
    this.api
      .modifierRegle(r.id, { nom: r.nom, metrique: r.metrique, operateur: r.operateur, seuil: l.seuil, severite: l.severite, active: l.active })
      .subscribe({
        next: (regle) => {
          this.lignes.update((liste) => liste.map((x) => (x.regle.id === regle.id ? versLigne(regle) : x)));
          this.succes.set(`Règle « ${regle.nom} » enregistrée.`);
          this.enCours.set(null);
          // la désactivation ou la sévérité peuvent avoir changé des alertes actives
          this.api.recharger();
        },
        error: (e) => {
          this.erreur.set(e?.error?.detail ?? 'Enregistrement impossible (service Alertes indisponible ?).');
          this.enCours.set(null);
        },
      });
  }

  private charger(): void {
    this.api.regles().subscribe({
      next: (regles) => {
        this.lignes.set(regles.map(versLigne));
        this.charge.set(true);
      },
      error: () => this.erreur.set('Le service Alertes ne répond pas (port 8082).'),
    });
  }
}

function versLigne(regle: RegleAlerte): Ligne {
  return { regle, seuil: regle.seuil, severite: regle.severite, active: regle.active };
}
