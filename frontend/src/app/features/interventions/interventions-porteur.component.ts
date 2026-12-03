import { Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import {
  COULEURS_STATUT_INTERVENTION,
  Intervention,
  LIBELLES_STATUT_INTERVENTION,
  Porteur,
  PreRemplissage,
} from '../../core/modeles';
import { AuthService } from '../../core/auth/auth.service';
import { InterventionsService } from '../../core/api/interventions.service';

const AFFICHEES = 5;

/**
 * Section « Interventions » du panneau de détail (BF7) : dernières interventions du Porteur (dans le périmètre de
 * l'utilisateur) et, pour ADMIN et OPERATEUR, un lien vers la création pré-remplie.
 */
@Component({
  selector: 'app-interventions-porteur',
  standalone: true,
  imports: [DatePipe, RouterLink],
  template: `
    <section class="interventions" aria-labelledby="titre-interventions">
      <div class="entete">
        <h3 id="titre-interventions">Interventions</h3>
        @if (peutCreer() && porteur().statutParc !== 'RETIRE') {
          <a class="creer" routerLink="/interventions" [queryParams]="creation()">Créer une intervention</a>
        }
      </div>
      <ul class="liste">
        @for (i of affichees(); track i.id) {
          <li>
            <div class="ligne">
              <span class="titre">#{{ i.id }} {{ i.titre }}</span>
              <span class="statut" [style.--c]="couleurs[i.statut]">{{ libelles[i.statut] }}</span>
            </div>
            <div class="discret">
              {{ i.datePrevue | date: 'dd/MM' }} · {{ i.technicienNom ?? 'non assignée' }}@if (i.rapport) { · {{ i.rapport }}}
            </div>
          </li>
        } @empty {
          <li class="discret">Aucune intervention.</li>
        }
      </ul>
    </section>
  `,
  styles: [`
    :host { display: block; }
    .interventions { margin-top: 8px; padding-top: 4px; border-top: 1px solid var(--bordure); }
    .entete { display: flex; justify-content: space-between; align-items: baseline; gap: 8px; }
    h3 { margin: 20px 0 8px; font-size: 14px; text-transform: uppercase; letter-spacing: .04em; color: var(--texte-discret); }
    .creer { font-size: 12px; font-weight: 500; color: var(--texte); }
    .discret { margin: 2px 0 0; color: var(--texte-discret); font-size: 12px; }
    .liste { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 8px; font-size: 13px; }
    .ligne { display: flex; justify-content: space-between; align-items: baseline; gap: 8px; }
    .titre { font-weight: 500; }
    .statut { flex: none; padding: 1px 7px; border-radius: 999px; font-size: 11px; font-weight: 600;
              color: var(--c); background: color-mix(in srgb, var(--c) 15%, transparent); border: 1px solid color-mix(in srgb, var(--c) 35%, transparent); }
  `],
})
export class InterventionsPorteurComponent {
  readonly porteur = input.required<Porteur>();

  private readonly api = inject(InterventionsService);
  private readonly auth = inject(AuthService);

  readonly interventions = signal<Intervention[]>([]);
  readonly couleurs = COULEURS_STATUT_INTERVENTION;
  readonly libelles = LIBELLES_STATUT_INTERVENTION;
  readonly peutCreer = computed(() => this.auth.permissions().gererInterventions);
  readonly affichees = computed(() => this.interventions().slice(0, AFFICHEES));
  readonly creation = computed<PreRemplissage>(() => ({ porteur: this.porteur().code }));

  constructor() {
    effect(() => {
      const code = this.porteur().code;
      untracked(() => {
        this.interventions.set([]);
        this.api.lister({ porteur: code }).subscribe({
          next: (liste) => this.interventions.set(liste),
          error: () => this.interventions.set([]),
        });
      });
    });
  }
}
