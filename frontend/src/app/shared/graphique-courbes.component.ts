import { Component, computed, input } from '@angular/core';

/** Une série d'un graphique : une valeur par catégorie (null = pas de donnée, la courbe s'interrompt). */
export interface Serie {
  nom: string;
  couleur: string;
  valeurs: (number | null)[];
}

const L = 640;
const H = 220;
const MARGE = { gauche: 44, droite: 12, haut: 12, bas: 28 };

/** Graduations « rondes » de 0 au maximum (au moins 1). */
export function graduations(max: number, n = 4): number[] {
  const brut = Math.max(max, 1) / n;
  const puissance = 10 ** Math.floor(Math.log10(brut));
  const pas = [1, 2, 2.5, 5, 10].map((m) => m * puissance).find((p) => p >= brut)!;
  return Array.from({ length: n + 1 }, (_, i) => +(i * pas).toFixed(6));
}

/** Courbes d'évolution (plusieurs séries), en SVG sans librairie. */
@Component({
  selector: 'app-graphique-courbes',
  standalone: true,
  template: `
    <figure>
      <figcaption>{{ titre() }}</figcaption>
      <svg [attr.viewBox]="'0 0 ' + L + ' ' + H" role="img" [attr.aria-label]="titre()">
        @for (g of graduationsY(); track g.valeur) {
          <line [attr.x1]="m.gauche" [attr.x2]="L - m.droite" [attr.y1]="g.y" [attr.y2]="g.y" class="grille" />
          <text [attr.x]="m.gauche - 6" [attr.y]="g.y + 4" class="axe" text-anchor="end">{{ g.valeur }}</text>
        }
        @for (c of etiquettesX(); track c.i) {
          <text [attr.x]="c.x" [attr.y]="H - 8" class="axe" text-anchor="middle">{{ c.libelle }}</text>
        }
        @for (s of traces(); track s.nom) {
          <path [attr.d]="s.chemin" fill="none" [attr.stroke]="s.couleur" stroke-width="2" stroke-linejoin="round" />
          @for (p of s.points; track $index) {
            <circle [attr.cx]="p.x" [attr.cy]="p.y" r="2.5" [attr.fill]="s.couleur">
              <title>{{ s.nom }} · {{ p.libelle }} : {{ p.valeur }}{{ unite() ? ' ' + unite() : '' }}</title>
            </circle>
          }
        }
      </svg>
      <div class="legende">
        @for (s of series(); track s.nom) {
          <span><span class="pastille" [style.background]="s.couleur"></span>{{ s.nom }}</span>
        }
      </div>
    </figure>
  `,
  styles: [`
    :host { display: block; }
    figure { margin: 0; }
    figcaption { font-size: 13px; font-weight: 600; margin-bottom: 4px; }
    svg { width: 100%; height: auto; display: block; }
    .grille { stroke: var(--bordure); stroke-width: 1; }
    .axe { font-size: 11px; fill: var(--texte-discret); }
    .legende { display: flex; flex-wrap: wrap; gap: 4px 14px; font-size: 12px; color: var(--texte-discret); }
    .pastille { display: inline-block; width: 10px; height: 10px; border-radius: 2px; margin-right: 5px; vertical-align: -1px; }
  `],
})
export class GraphiqueCourbesComponent {
  readonly titre = input.required<string>();
  readonly categories = input.required<string[]>();
  readonly series = input.required<Serie[]>();
  readonly unite = input<string>('');
  /** Maximum de l'axe (ex. 100 pour des %) ; par défaut le maximum des données. */
  readonly max = input<number | undefined>(undefined);

  readonly L = L;
  readonly H = H;
  readonly m = MARGE;

  private readonly echelle = computed(() => {
    const valeurs = this.series().flatMap((s) => s.valeurs).filter((v): v is number => v !== null);
    const g = graduations(this.max() ?? Math.max(0, ...valeurs));
    return g[g.length - 1];
  });

  readonly graduationsY = computed(() =>
    graduations(this.echelle()).map((valeur) => ({ valeur, y: this.y(valeur) })),
  );

  readonly etiquettesX = computed(() => {
    const c = this.categories();
    const pas = Math.max(1, Math.ceil(c.length / 10));
    return c.map((libelle, i) => ({ libelle, i, x: this.x(i) })).filter((e) => e.i % pas === 0);
  });

  readonly traces = computed(() =>
    this.series().map((s) => {
      const points = s.valeurs
        .map((v, i) => (v === null ? null : { x: this.x(i), y: this.y(v), valeur: v, libelle: this.categories()[i] }))
        .filter((p): p is { x: number; y: number; valeur: number; libelle: string } => p !== null);
      let chemin = '';
      let enCours = false;
      s.valeurs.forEach((v, i) => {
        if (v === null) {
          enCours = false;
          return;
        }
        chemin += `${enCours ? 'L' : 'M'}${this.x(i).toFixed(1)},${this.y(v).toFixed(1)} `;
        enCours = true;
      });
      return { nom: s.nom, couleur: s.couleur, chemin: chemin.trim(), points };
    }),
  );

  private x(i: number): number {
    const n = this.categories().length;
    const largeur = L - MARGE.gauche - MARGE.droite;
    return MARGE.gauche + (n <= 1 ? largeur / 2 : (i / (n - 1)) * largeur);
  }

  private y(v: number): number {
    const hauteur = H - MARGE.haut - MARGE.bas;
    return MARGE.haut + hauteur - (v / (this.echelle() || 1)) * hauteur;
  }
}
