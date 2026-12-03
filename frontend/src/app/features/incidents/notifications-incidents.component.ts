import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IncidentsService } from '../../core/api/incidents.service';
import { LIBELLES_ESCALADE } from '../../core/modeles';

/**
 * Notifications d'escalade en temps réel (BF11) : rappel aux opérateurs, escalade niveau 1 au responsable TPOT,
 * niveau 2 à la Direction. Bandeaux temporaires sous ceux des alertes.
 */
@Component({
  selector: 'app-notifications-incidents',
  standalone: true,
  imports: [RouterLink],
  template: `
    <div class="pile" aria-live="assertive" aria-atomic="false">
      @for (n of incidents.notifications(); track n.id) {
        <div class="notification" role="alert" [class.niveau2]="n.niveau === 'ESCALADE_2'">
          <div class="contenu">
            <strong>{{ libelles[n.niveau] }}</strong>
            <span>{{ n.message }}</span>
          </div>
          <div class="actions">
            <a [routerLink]="['/incidents', n.incidentId]" (click)="incidents.fermerNotification(n.id)">Voir</a>
            <button type="button" (click)="incidents.fermerNotification(n.id)" aria-label="Fermer la notification">×</button>
          </div>
        </div>
      }
    </div>
  `,
  styles: [`
    .pile {
      position: fixed; top: 12px; left: 12px; z-index: 1000;
      display: flex; flex-direction: column; gap: 8px; width: min(380px, calc(100vw - 32px));
    }
    .notification {
      --c: #fb923c;
      display: flex; justify-content: space-between; gap: 10px; padding: 10px 12px;
      border-radius: 10px; border: 1px solid color-mix(in srgb, var(--c) 45%, transparent);
      border-left: 5px solid var(--c); background: var(--surface); color: var(--texte);
      box-shadow: 0 8px 24px rgb(0 0 0 / 0.5);
    }
    .notification.niveau2 { --c: #f87171; }
    .contenu { display: flex; flex-direction: column; gap: 2px; font-size: 13px; }
    .actions { display: flex; align-items: flex-start; gap: 8px; }
    .actions a { font-size: 12px; color: var(--texte); }
    button { border: 0; background: transparent; color: var(--texte-discret); font-size: 18px; cursor: pointer; line-height: 1; }
  `],
})
export class NotificationsIncidentsComponent {
  readonly incidents = inject(IncidentsService);
  readonly libelles = LIBELLES_ESCALADE;
}
