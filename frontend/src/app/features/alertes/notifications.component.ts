import { Component, inject } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { COULEURS_SEVERITE } from '../../core/modeles';
import { AlertesService, NotificationAlertes, listerPorteurs, resumerNotification } from '../../core/api/alertes.service';

/**
 * Bandeaux temporaires en haut à droite. Une rafale d'alertes (ex. tout le parc hors ligne d'un coup)
 * donne une seule notification « 27 nouvelles alertes critiques » au lieu de 27 bandeaux.
 */
@Component({
  selector: 'app-notifications',
  standalone: true,
  imports: [DatePipe, RouterLink],
  template: `
    <div class="pile" aria-live="assertive" aria-atomic="false">
      @for (n of alertes.notifications(); track n.id) {
        @let resume = resumer(n);
        <div class="notification" role="alert" [style.--c]="couleurs[resume.severite]">
          <div class="contenu">
            <strong>{{ resume.titre }}</strong>
            @if (n.alertes.length === 1) {
              <span class="code">{{ n.alertes[0].porteurCode }}</span>
              <span>{{ n.alertes[0].message }}</span>
              <span class="heure">{{ n.alertes[0].ouverteAt | date: 'HH:mm:ss' }}</span>
            } @else {
              @if (resume.repartition) {
                <span>{{ resume.repartition }}</span>
              }
              <span class="codes">{{ porteurs(n) }}</span>
            }
          </div>
          <div class="actions">
            <a routerLink="/" fragment="alertes" (click)="alertes.fermerNotification(n.id)">Voir</a>
            <button type="button" (click)="alertes.fermerNotification(n.id)" aria-label="Fermer la notification">×</button>
          </div>
        </div>
      }
    </div>
  `,
  styles: [`
    .pile {
      position: fixed; top: 12px; right: 12px; z-index: 1000;
      display: flex; flex-direction: column; gap: 8px; width: min(360px, calc(100vw - 32px));
    }
    .notification {
      display: flex; justify-content: space-between; gap: 10px; padding: 10px 12px;
      border-radius: 10px; border: 1px solid color-mix(in srgb, var(--c) 45%, transparent);
      border-left: 5px solid var(--c); background: var(--surface); color: var(--texte);
      box-shadow: 0 8px 24px rgb(0 0 0 / 0.5); animation: arrivee 0.2s ease-out;
    }
    .contenu { display: flex; flex-direction: column; gap: 2px; font-size: 13px; min-width: 0; }
    strong { color: var(--c); }
    .code { font-weight: 600; }
    .codes { color: var(--texte-discret); font-size: 12px; }
    .heure { color: var(--texte-discret); font-size: 12px; font-variant-numeric: tabular-nums; }
    .actions { display: flex; flex-direction: column; align-items: flex-end; gap: 6px; }
    .actions a { font-size: 12px; color: var(--texte); }
    .actions button {
      border: 0; background: none; color: var(--texte-discret); font-size: 20px; line-height: 1; cursor: pointer;
    }
    @keyframes arrivee { from { transform: translateY(-8px); opacity: 0; } }
    @media (prefers-reduced-motion: reduce) { .notification { animation: none; } }
  `],
})
export class NotificationsComponent {
  readonly alertes = inject(AlertesService);
  readonly couleurs = COULEURS_SEVERITE;

  resumer(n: NotificationAlertes) {
    return resumerNotification(n.alertes);
  }

  porteurs(n: NotificationAlertes): string {
    return listerPorteurs(n.alertes);
  }
}
