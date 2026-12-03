import { Component, inject, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DatePipe } from '@angular/common';
import { COULEURS_SEVERITE, LIBELLES_SEVERITE, accorder, depuisAlerte, depuisAlertePreventive } from '../../core/modeles';
import { AuthService } from '../../core/auth/auth.service';
import { AlertesService } from '../../core/api/alertes.service';

/** Alertes actives (ouvertes et acquittées), mises à jour en temps réel. */
@Component({
  selector: 'app-panneau-alertes',
  standalone: true,
  imports: [DatePipe, RouterLink],
  template: `
    <header class="entete">
      <h2>Alertes</h2>
      <span class="resume">
        {{ alertes.nonAcquittees() }} {{ accorder(alertes.nonAcquittees(), 'ouverte') }}
        · {{ alertes.actives().length - alertes.nonAcquittees() }}
        {{ accorder(alertes.actives().length - alertes.nonAcquittees(), 'acquittée') }}
      </span>
      <span class="direct" [class.hors-ligne]="!alertes.connecte()"
            [title]="alertes.connecte() ? 'Alertes reçues en temps réel' : 'Temps réel interrompu, nouvel essai toutes les 5 s'">
        <span class="voyant"></span>{{ alertes.connecte() ? 'En direct' : alertes.probleme() ? 'Hors direct : ' + alertes.probleme() : 'Connexion…' }}
      </span>
    </header>

    @if (erreur(); as e) {
      <p class="erreur" role="alert">{{ e }}</p>
    }

    @if (alertes.actives().length === 0) {
      <p class="vide">Aucune alerte active.</p>
    } @else {
      <div class="tableau-conteneur">
        <table>
          <thead>
            <tr>
              <th>Sévérité</th>
              <th>Porteur</th>
              <th>Message</th>
              <th class="num">Heure</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            @for (a of alertes.actives(); track a.id) {
              <tr [class.acquittee]="a.statut === 'ACQUITTEE'">
                <td><span class="severite" [style.--c]="couleurs[a.severite]">{{ libelles[a.severite] }}</span></td>
                <td>
                  <button type="button" class="lien" (click)="porteur.emit(a.porteurCode)"
                          [attr.aria-label]="'Voir ' + a.porteurCode + ' sur la carte'">{{ a.porteurCode }}</button>
                </td>
                <td>
                  @if (a.type === 'PREDICTION') {
                    <span class="preventive" title="Alerte préventive de l'IA (prédiction)">Préventive (IA)</span>
                  }
                  {{ a.message }}
                  @if (a.interventionId) {
                    <span class="discret">intervention #{{ a.interventionId }} terminée : résolution à la prochaine mesure</span>
                  }
                </td>
                <td class="num">{{ a.ouverteAt | date: 'HH:mm:ss' }}</td>
                <td class="num">
                  @if (a.statut === 'OUVERTE' && auth.permissions().agirSurAlertes) {
                    <button type="button" class="acquitter" (click)="acquitter(a.id)" [disabled]="enCours() === a.id">
                      Acquitter
                    </button>
                  } @else if (a.statut === 'OUVERTE') {
                    <span class="discret">à acquitter</span>
                  } @else {
                    <span class="discret">acquittée {{ a.acquitteeAt | date: 'HH:mm' }}</span>
                  }
                  @if (auth.permissions().gererInterventions && !a.interventionId) {
                    @if (a.type === 'PREDICTION') {
                      <a class="intervention" routerLink="/interventions" [queryParams]="depuisAlertePreventive(a)"
                         [attr.aria-label]="'Planifier une intervention préventive pour ' + a.porteurCode">Planifier une intervention préventive</a>
                    } @else {
                      <a class="intervention" routerLink="/interventions" [queryParams]="depuisAlerte(a)"
                         [attr.aria-label]="'Créer une intervention pour ' + a.porteurCode">Créer une intervention</a>
                    }
                  }
                </td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    }
  `,
  styles: [`
    .preventive { display: inline-block; margin-right: 6px; padding: 1px 7px; border-radius: 999px; font-size: 11px;
                  font-weight: 600; color: var(--ia); background: color-mix(in srgb, var(--ia) 15%, transparent); }
    :host { display: block; }
    .entete { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; margin-bottom: 8px; }
    h2 { margin: 0; font-size: 16px; }
    .resume { color: var(--texte-discret); font-size: 13px; }
    .direct { margin-left: auto; display: inline-flex; align-items: center; gap: 6px; font-size: 12px; color: var(--ok); }
    .direct.hors-ligne { color: var(--texte-discret); }
    .voyant { width: 8px; height: 8px; border-radius: 50%; background: currentColor; }
    .erreur { margin: 0 0 8px; color: var(--panne); font-size: 13px; }
    .vide { margin: 0; padding: 16px 0; color: var(--texte-discret); }
    .tableau-conteneur { overflow: auto; max-height: 280px; }
    table { width: 100%; border-collapse: collapse; font-size: 13px; }
    th { position: sticky; top: 0; background: var(--surface); text-align: left; font-weight: 500;
         color: var(--texte-discret); font-size: 12px; padding: 6px 8px; border-bottom: 1px solid var(--bordure); }
    td { padding: 7px 8px; border-bottom: 1px solid var(--bordure); vertical-align: middle; }
    tr.acquittee { opacity: 0.65; }
    .num { text-align: right; white-space: nowrap; font-variant-numeric: tabular-nums; }
    .severite { display: inline-block; padding: 2px 8px; border-radius: 999px; font-size: 12px; font-weight: 600;
                color: var(--c); background: color-mix(in srgb, var(--c) 15%, transparent); border: 1px solid color-mix(in srgb, var(--c) 35%, transparent); }
    .lien { border: 0; padding: 0; background: none; font: inherit; font-weight: 600; color: var(--texte);
            text-decoration: underline; text-underline-offset: 2px; cursor: pointer; }
    .acquitter { font: inherit; font-size: 12px; font-weight: 500; padding: 4px 10px; border-radius: 6px;
                 border: 1px solid var(--bordure); background: var(--surface); color: var(--texte); cursor: pointer; }
    .intervention { display: block; margin-top: 4px; font-size: 12px; color: var(--texte); white-space: nowrap; }
    .acquitter:hover:not(:disabled) { background: var(--survol); }
    .discret { color: var(--texte-discret); font-size: 12px; }
  `],
})
export class PanneauAlertesComponent {
  readonly alertes = inject(AlertesService);
  readonly auth = inject(AuthService);
  readonly porteur = output<string>();
  readonly enCours = signal<number | null>(null);
  readonly erreur = signal<string | null>(null);

  readonly accorder = accorder;
  readonly depuisAlerte = depuisAlerte;
  readonly depuisAlertePreventive = depuisAlertePreventive;
  readonly couleurs = COULEURS_SEVERITE;
  readonly libelles = LIBELLES_SEVERITE;

  acquitter(id: number): void {
    this.enCours.set(id);
    this.erreur.set(null);
    this.alertes.acquitter(id).subscribe({
      next: () => this.enCours.set(null),
      error: (e) => {
        this.enCours.set(null);
        this.erreur.set(e?.error?.detail ?? "Impossible d'acquitter l'alerte (service Alertes indisponible ?).");
        this.alertes.recharger();
      },
    });
  }
}
