import { Component, computed, input } from '@angular/core';
import { Serie, graduations } from './graphique-courbes.component';

const L = 640;
const H = 220;
const MARGE = { gauche: 44, droite: 12, haut: 12, bas: 28 };

/** Barres groupées (une couleur par série) : comparaison par ville, par heure, par sévérité… En SVG, sans librairie. */
@Component({
  selector: 'app-graphique-barres',
  standalone: true,
  template: `
    <figure>
      <figcaption>{{ titre() }}</figcaption>
      <svg [attr.viewBox]="'0 0 ' + L + ' ' + H" role="img" [attr.aria-label]="titre()">
        @for (g of graduationsY(); track g.valeur) {
          <line [attr.x1]="m.gauche" [attr.x2]="L - m.droite" [attr.y1]="g.y" [attr.y2]="g.y" class="grille" />
          <text [attr.x]="m.gauche - 6" [attr.y]="g.y + 4" class="axe" text-anchor="end">{{ g.valeur }}</text>
        }
        @for (b of barres(); track b.cle) {
          <rect class="barre" [attr.x]="b.x" [attr.y]="b.y" [attr.width]="b.largeur" [attr.height]="b.hauteur" [attr.fill]="b.couleur">
            <title>{{ b.titre }}</title>
          </rect>
        }
        @for (c of etiquettesX(); track c.i) {
          <text [attr.x]="c.x" [attr.y]="H - 8" class="axe" text-anchor="middle">{{ c.libelle }}</text>
        }
      </svg>
      @if (series().length > 1) {
        <div class="legende">
          @for (s of series(); track s.nom) {
            <span><span class="pastille" [style.background]="s.couleur"></span>{{ s.nom }}</span>
          }
        </div>
      }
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
export class GraphiqueBarresComponent {
  readonly titre = input.required<string>();
  readonly categories = input.required<string[]>();
  readonly series = input.required<Serie[]>();
  readonly unite = input<string>('');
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

  private readonly largeurGroupe = computed(() => (L - MARGE.gauche - MARGE.droite) / Math.max(1, this.categories().length));

  readonly etiquettesX = computed(() => {
    const c = this.categories();
    const pas = Math.max(1, Math.ceil(c.length / 12));
    return c.map((libelle, i) => ({ libelle, i, x: MARGE.gauche + (i + 0.5) * this.largeurGroupe() }))
      .filter((e) => e.i % pas === 0);
  });

  readonly barres = computed(() => {
    const series = this.series();
    const groupe = this.largeurGroupe();
    const largeur = (groupe * 0.75) / Math.max(1, series.length);
    return this.categories().flatMap((categorie, i) =>
      series
        .map((s, j) => {
          const v = s.valeurs[i];
          if (v === null || v === undefined) {
            return null;
          }
          const y = this.y(v);
          return {
            cle: `${i}-${j}`,
            x: MARGE.gauche + i * groupe + groupe * 0.125 + j * largeur,
            y,
            largeur: Math.max(1, largeur - 1),
            hauteur: Math.max(0, H - MARGE.bas - y),
            couleur: s.couleur,
            titre: `${s.nom} · ${categorie} : ${v}${this.unite() ? ' ' + this.unite() : ''}`,
          };
        })
        .filter((b) => b !== null),
    );
  });

  private y(v: number): number {
    const hauteur = H - MARGE.haut - MARGE.bas;
    return MARGE.haut + hauteur - (v / (this.echelle() || 1)) * hauteur;
  }
}
