import { Component, computed, input } from '@angular/core';

const LARGEUR = 300;
const HAUTEUR = 56;

/** Petite courbe d'évolution, sans librairie de graphiques. */
@Component({
  selector: 'app-sparkline',
  standalone: true,
  template: `
    <svg [attr.viewBox]="'0 0 ' + largeur + ' ' + hauteur" preserveAspectRatio="none" role="img"
         [attr.aria-label]="libelle()">
      @if (chemin()) {
        <path [attr.d]="chemin()" fill="none" [attr.stroke]="couleur()" stroke-width="2"
              vector-effect="non-scaling-stroke" stroke-linejoin="round" />
      } @else {
        <text x="0" y="32" class="vide">En attente de mesures…</text>
      }
    </svg>
  `,
  styles: [`
    :host { display: block; }
    svg { width: 100%; height: 56px; display: block; }
    .vide { font-size: 12px; fill: var(--texte-discret); }
  `],
})
export class SparklineComponent {
  readonly valeurs = input.required<number[]>();
  readonly couleur = input<string>('#60a5fa');
  readonly min = input<number | undefined>(undefined);
  readonly max = input<number | undefined>(undefined);
  readonly libelle = input<string>('évolution');

  readonly largeur = LARGEUR;
  readonly hauteur = HAUTEUR;

  readonly chemin = computed(() => {
    const v = this.valeurs();
    if (v.length < 2) {
      return '';
    }
    const bas = this.min() ?? Math.min(...v);
    const haut = this.max() ?? Math.max(...v);
    const ecart = haut - bas || 1;
    return v
      .map((y, i) => {
        const x = (i / (v.length - 1)) * LARGEUR;
        const yPx = HAUTEUR - 3 - ((y - bas) / ecart) * (HAUTEUR - 6);
        return `${i === 0 ? 'M' : 'L'}${x.toFixed(1)},${yPx.toFixed(1)}`;
      })
      .join(' ');
  });
}
